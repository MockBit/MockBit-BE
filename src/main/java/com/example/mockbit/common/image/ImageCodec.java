package com.example.mockbit.common.image;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.function.IntBinaryOperator;

/**
 * 올라온 사진 파일을 읽고, 다시 그리고, 새 파일로 쓰는 공통 기능. 프로필 사진과 글 사진이 함께 쓴다.
 * <p>
 * 받은 파일을 그대로 두지 않고 픽셀만 읽어 새 파일로 쓰기 위한 도구다. 그래서 사진에 들어 있던 촬영 위치 같은
 * 부가 정보가 남지 않고, 사진인 척하는 다른 파일이 저장되지도 않는다.
 * 무엇이 잘못됐는지 알리는 오류 코드만 쓰는 곳마다 다르므로 만들 때 받는다.
 */
public final class ImageCodec {

    /** 이보다 화소가 많은 사진은 풀어 보지 않고 거부한다. 서버 메모리와 시간을 지키기 위한 한도다. */
    public static final long MAX_PIXELS = 16_000_000L;
    public static final String JPEG = "jpg";
    public static final String PNG = "png";
    private static final float JPEG_QUALITY = 0.88f;

    static {
        // 디스크에 임시 파일을 만들지 않는다.
        ImageIO.setUseCache(false);
    }

    private final ErrorCodes errors;

    public ImageCodec(ErrorCodes errors) {
        this.errors = errors;
    }

    /**
     * 파일 이름이나 보내 준 형식 이름은 믿지 않고 파일의 첫 바이트들로 형식을 가려낸다.
     */
    public SourceFormat detect(byte[] content) {
        return SourceFormat.detect(content)
                .orElseThrow(() -> new MockBitException(errors.typeNotSupported()));
    }

    /**
     * 사진을 메모리에 푼다.
     *
     * @param subsampling (원본 너비, 원본 높이)를 받아 몇 화소마다 하나씩 읽을지 답한다.
     *                    큰 사진을 필요한 크기의 두 배쯤만 남기고 건너뛰며 읽어, 원본 전체를 메모리에 올리지 않기 위한 값이다.
     */
    public BufferedImage decode(byte[] original, SourceFormat format, IntBinaryOperator subsampling) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.formatName);
        if (!readers.hasNext()) {
            throw new MockBitException(errors.typeNotSupported());
        }
        ImageReader reader = readers.next();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0) {
                throw new MockBitException(errors.typeNotSupported());
            }
            if ((long) width * height > MAX_PIXELS) {
                throw new MockBitException(errors.dimensionTooLarge());
            }
            ImageReadParam param = reader.getDefaultReadParam();
            int step = Math.max(1, subsampling.applyAsInt(width, height));
            param.setSourceSubsampling(step, step, 0, 0);
            BufferedImage image = reader.read(0, param);
            if (image == null) {
                throw new MockBitException(errors.typeNotSupported());
            }
            return image;
        } catch (MockBitException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // 머리 부분만 사진이고 내용은 깨진 파일
            throw new MockBitException(errors.typeNotSupported());
        } finally {
            reader.dispose();
        }
    }

    /**
     * @param formatName {@link #JPEG} 또는 {@link #PNG}
     */
    public byte[] encode(BufferedImage image, String formatName) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(formatName);
        if (!writers.hasNext()) {
            throw new MockBitException(errors.saveFailed());
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (JPEG.equals(formatName)) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new MockBitException(errors.saveFailed());
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /**
     * 원본의 한 부분(x, y에서 sourceWidth × sourceHeight)을 targetWidth × targetHeight 크기의 새 그림으로 그린다.
     *
     * @param type 새 그림의 종류. BufferedImage.TYPE_INT_RGB 또는 TYPE_INT_ARGB
     */
    public static BufferedImage draw(BufferedImage source, int x, int y, int sourceWidth, int sourceHeight,
                                     int targetWidth, int targetHeight, int type) {
        BufferedImage result = new BufferedImage(targetWidth, targetHeight, type);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, x, y, x + sourceWidth, y + sourceHeight, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }

    /**
     * 사진을 촬영 방향 값(EXIF Orientation, 1~8)대로 바로 세운다. 5~8은 가로와 세로가 서로 바뀐다.
     */
    public static BufferedImage upright(BufferedImage image, int orientation) {
        if (orientation <= ExifOrientation.NORMAL || orientation > 8) {
            return image;
        }
        int width = image.getWidth();
        int height = image.getHeight();
        boolean turned = orientation >= 5;
        int resultWidth = turned ? height : width;
        int resultHeight = turned ? width : height;
        int right = width - 1;
        int bottom = height - 1;

        int[] source = image.getRGB(0, 0, width, height, null, 0, width);
        int[] target = new int[source.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int targetX;
                int targetY;
                switch (orientation) {
                    case 2 -> { // 좌우 뒤집기
                        targetX = right - x;
                        targetY = y;
                    }
                    case 3 -> { // 180도
                        targetX = right - x;
                        targetY = bottom - y;
                    }
                    case 4 -> { // 상하 뒤집기
                        targetX = x;
                        targetY = bottom - y;
                    }
                    case 5 -> { // 대각선 뒤집기
                        targetX = y;
                        targetY = x;
                    }
                    case 6 -> { // 시계 방향 90도
                        targetX = bottom - y;
                        targetY = x;
                    }
                    case 7 -> { // 반대 대각선 뒤집기
                        targetX = bottom - y;
                        targetY = right - x;
                    }
                    default -> { // 8: 반시계 방향 90도
                        targetX = y;
                        targetY = right - x;
                    }
                }
                target[targetY * resultWidth + targetX] = source[y * width + x];
            }
        }
        int type = image.getType() != BufferedImage.TYPE_CUSTOM ? image.getType()
                : image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage result = new BufferedImage(resultWidth, resultHeight, type);
        result.setRGB(0, 0, resultWidth, resultHeight, target, 0, resultWidth);
        return result;
    }

    /**
     * 사진을 받지 못할 때 알릴 오류 코드.
     *
     * @param typeNotSupported  받지 않는 형식이거나 깨진 파일
     * @param dimensionTooLarge 화소가 {@link #MAX_PIXELS}보다 많음
     * @param saveFailed        새 파일로 쓰지 못함
     */
    public record ErrorCodes(
            MockbitErrorCode typeNotSupported,
            MockbitErrorCode dimensionTooLarge,
            MockbitErrorCode saveFailed
    ) {
    }
}
