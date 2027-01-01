package com.example.mockbit.user.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.ProfileImageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * 올라온 사진을 프로필 사진으로 다시 만든다.
 * <p>
 * 받은 파일을 그대로 두지 않고 픽셀만 읽어 새 파일로 저장한다. 그래서 사진에 들어 있던 촬영 위치 같은 부가 정보가 남지 않고,
 * 사진인 척하는 다른 파일이 저장되지도 않는다. 결과는 가운데를 기준으로 자른 정사각형이다.
 */
@Component
public class ProfileImageProcessor {

    /** 이보다 화소가 많은 사진은 풀어 보지 않고 거부한다. 서버 메모리와 시간을 지키기 위한 한도다. */
    static final long MAX_PIXELS = 16_000_000L;
    private static final float JPEG_QUALITY = 0.88f;

    static {
        // 디스크에 임시 파일을 만들지 않는다.
        ImageIO.setUseCache(false);
    }

    private final int outputSize;

    @Autowired
    public ProfileImageProcessor(ProfileImageProperties properties) {
        this(properties.size());
    }

    public ProfileImageProcessor(int outputSize) {
        this.outputSize = outputSize;
    }

    public ProcessedProfileImage process(byte[] original) {
        SourceFormat format = SourceFormat.detect(original);
        BufferedImage source = decode(original, format);
        boolean transparent = source.getTransparency() != Transparency.OPAQUE;

        BufferedImage square = cropToSquare(source, transparent);
        if (format == SourceFormat.JPEG) {
            square = rotate(square, ExifOrientation.read(original));
        }
        return transparent
                ? new ProcessedProfileImage(encode(square, "png"), "png")
                : new ProcessedProfileImage(encode(square, "jpg"), "jpg");
    }

    /**
     * 큰 사진은 필요한 크기의 두 배쯤만 남기고 건너뛰며 읽어, 원본 전체를 메모리에 올리지 않는다.
     */
    private BufferedImage decode(byte[] original, SourceFormat format) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.formatName);
        if (!readers.hasNext()) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
        }
        ImageReader reader = readers.next();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0) {
                throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
            }
            if ((long) width * height > MAX_PIXELS) {
                throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_DIMENSION_TOO_LARGE);
            }
            ImageReadParam param = reader.getDefaultReadParam();
            int step = Math.max(1, Math.min(width, height) / (outputSize * 2));
            param.setSourceSubsampling(step, step, 0, 0);
            BufferedImage image = reader.read(0, param);
            if (image == null) {
                throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
            }
            return image;
        } catch (MockBitException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // 머리 부분만 사진이고 내용은 깨진 파일
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
        } finally {
            reader.dispose();
        }
    }

    /**
     * 가운데 정사각형을 잘라 한 변이 outputSize 이하가 되게 줄인다. 작은 사진은 키우지 않는다.
     * 한 번에 크게 줄이면 거칠어지므로 절반씩 줄여 간다.
     */
    private BufferedImage cropToSquare(BufferedImage source, boolean transparent) {
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        int type = transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        int target = Math.min(side, outputSize);

        BufferedImage current = draw(source, x, y, side, nextSize(side, target), type);
        while (current.getWidth() > target) {
            int size = current.getWidth();
            current = draw(current, 0, 0, size, nextSize(size, target), type);
        }
        return current;
    }

    private int nextSize(int current, int target) {
        return Math.max(target, current / 2);
    }

    private BufferedImage draw(BufferedImage source, int x, int y, int sourceSide, int targetSide, int type) {
        BufferedImage result = new BufferedImage(targetSide, targetSide, type);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, targetSide, targetSide, x, y, x + sourceSide, y + sourceSide, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    /**
     * 정사각형 사진을 촬영 방향 값대로 바로 세운다.
     */
    static BufferedImage rotate(BufferedImage square, int orientation) {
        if (orientation <= ExifOrientation.NORMAL || orientation > 8) {
            return square;
        }
        int size = square.getWidth();
        int last = size - 1;
        BufferedImage result = new BufferedImage(size, size, square.getType());
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int color = square.getRGB(x, y);
                switch (orientation) {
                    case 2 -> result.setRGB(last - x, y, color);        // 좌우 뒤집기
                    case 3 -> result.setRGB(last - x, last - y, color); // 180도
                    case 4 -> result.setRGB(x, last - y, color);        // 상하 뒤집기
                    case 5 -> result.setRGB(y, x, color);               // 대각선 뒤집기
                    case 6 -> result.setRGB(last - y, x, color);        // 시계 방향 90도
                    case 7 -> result.setRGB(last - y, last - x, color); // 반대 대각선 뒤집기
                    default -> result.setRGB(y, last - x, color);       // 8: 반시계 방향 90도
                }
            }
        }
        return result;
    }

    private byte[] encode(BufferedImage image, String formatName) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(formatName);
        if (!writers.hasNext()) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_SAVE_FAILED);
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if ("jpg".equals(formatName)) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_SAVE_FAILED);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /**
     * 받는 형식. 파일 이름이나 보내 준 형식 이름은 믿지 않고 파일의 첫 바이트들로 가려낸다.
     */
    enum SourceFormat {
        JPEG("jpeg"),
        PNG("png"),
        GIF("gif");

        private static final int[] PNG_SIGNATURE = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

        private final String formatName;

        SourceFormat(String formatName) {
            this.formatName = formatName;
        }

        static SourceFormat detect(byte[] content) {
            if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
                return JPEG;
            }
            if (startsWith(content, PNG_SIGNATURE)) {
                return PNG;
            }
            if (startsWith(content, 'G', 'I', 'F', '8', '7', 'a') || startsWith(content, 'G', 'I', 'F', '8', '9', 'a')) {
                return GIF;
            }
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED);
        }

        private static boolean startsWith(byte[] content, int... signature) {
            if (content == null || content.length < signature.length) {
                return false;
            }
            for (int i = 0; i < signature.length; i++) {
                if ((content[i] & 0xFF) != signature[i]) {
                    return false;
                }
            }
            return true;
        }
    }
}
