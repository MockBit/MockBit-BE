package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.image.ExifOrientation;
import com.example.mockbit.common.image.ImageCodec;
import com.example.mockbit.common.image.SourceFormat;
import com.example.mockbit.common.properties.PostImageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.awt.Transparency;
import java.awt.image.BufferedImage;

/**
 * 올라온 사진을 글에 붙일 사진으로 다시 만든다.
 * <p>
 * 받은 파일을 그대로 두지 않고 픽셀만 읽어 새 파일로 저장한다. 그래서 사진에 들어 있던 촬영 위치 같은 부가 정보가 남지 않고,
 * 사진인 척하는 다른 파일이 저장되지도 않는다. 비율은 그대로 두고, 긴 변이 maxSide를 넘을 때만 줄인다.
 * 움직이는 GIF는 첫 장면만 남는다.
 */
@Component
@EnableConfigurationProperties(PostImageProperties.class)
public class PostImageProcessor {

    private static final ImageCodec CODEC = new ImageCodec(new ImageCodec.ErrorCodes(
            MockbitErrorCode.POST_IMAGE_TYPE_NOT_SUPPORTED,
            MockbitErrorCode.POST_IMAGE_DIMENSION_TOO_LARGE,
            MockbitErrorCode.POST_IMAGE_SAVE_FAILED));

    private final int maxSide;

    @Autowired
    public PostImageProcessor(PostImageProperties properties) {
        this(properties.maxSide());
    }

    public PostImageProcessor(int maxSide) {
        this.maxSide = maxSide;
    }

    public ProcessedPostImage process(byte[] original) {
        SourceFormat format = CODEC.detect(original);
        // 큰 사진은 필요한 크기의 두 배쯤만 남기고 건너뛰며 읽는다.
        BufferedImage source = CODEC.decode(original, format,
                (width, height) -> Math.max(width, height) / (maxSide * 2));
        boolean alpha = source.getTransparency() != Transparency.OPAQUE;

        BufferedImage fitted = fit(source, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        if (alpha && !hasTransparentPixel(fitted)) {
            // 화면 캡처처럼 투명도 칸은 있지만 실제로 투명한 곳이 없는 사진은 훨씬 작은 JPEG로 저장한다.
            fitted = ImageCodec.draw(fitted, 0, 0, fitted.getWidth(), fitted.getHeight(),
                    fitted.getWidth(), fitted.getHeight(), BufferedImage.TYPE_INT_RGB);
            alpha = false;
        }
        if (format == SourceFormat.JPEG) {
            fitted = ImageCodec.upright(fitted, ExifOrientation.read(original));
        }
        String extension = alpha ? ImageCodec.PNG : ImageCodec.JPEG;
        return new ProcessedPostImage(CODEC.encode(fitted, extension), extension, fitted.getWidth(), fitted.getHeight());
    }

    /**
     * 긴 변이 maxSide 이하가 되게 비율을 지켜 줄인다. 작은 사진은 키우지 않는다.
     * 한 번에 크게 줄이면 거칠어지므로 절반씩 줄여 간다.
     */
    private BufferedImage fit(BufferedImage source, int type) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longSide = Math.max(width, height);
        int targetLongSide = Math.min(longSide, maxSide);
        int targetWidth = scaled(width, targetLongSide, longSide);
        int targetHeight = scaled(height, targetLongSide, longSide);

        BufferedImage current = source;
        do {
            int nextWidth = Math.max(targetWidth, current.getWidth() / 2);
            int nextHeight = Math.max(targetHeight, current.getHeight() / 2);
            current = ImageCodec.draw(current, 0, 0, current.getWidth(), current.getHeight(), nextWidth, nextHeight, type);
        } while (current.getWidth() > targetWidth || current.getHeight() > targetHeight);
        return current;
    }

    private static int scaled(int side, int targetLongSide, int longSide) {
        return Math.max(1, Math.round((float) side * targetLongSide / longSide));
    }

    private static boolean hasTransparentPixel(BufferedImage image) {
        int width = image.getWidth();
        int[] row = new int[width];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int argb : row) {
                if ((argb >>> 24) != 0xFF) {
                    return true;
                }
            }
        }
        return false;
    }
}
