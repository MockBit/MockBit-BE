package com.example.mockbit.user.application;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.image.ExifOrientation;
import com.example.mockbit.common.image.ImageCodec;
import com.example.mockbit.common.image.SourceFormat;
import com.example.mockbit.common.properties.ProfileImageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.awt.Transparency;
import java.awt.image.BufferedImage;

/**
 * 올라온 사진을 프로필 사진으로 다시 만든다.
 * <p>
 * 받은 파일을 그대로 두지 않고 픽셀만 읽어 새 파일로 저장한다. 그래서 사진에 들어 있던 촬영 위치 같은 부가 정보가 남지 않고,
 * 사진인 척하는 다른 파일이 저장되지도 않는다. 결과는 가운데를 기준으로 자른 정사각형이다.
 */
@Component
public class ProfileImageProcessor {

    private static final ImageCodec CODEC = new ImageCodec(new ImageCodec.ErrorCodes(
            MockbitErrorCode.PROFILE_IMAGE_TYPE_NOT_SUPPORTED,
            MockbitErrorCode.PROFILE_IMAGE_DIMENSION_TOO_LARGE,
            MockbitErrorCode.PROFILE_IMAGE_SAVE_FAILED));

    private final int outputSize;

    @Autowired
    public ProfileImageProcessor(ProfileImageProperties properties) {
        this(properties.size());
    }

    public ProfileImageProcessor(int outputSize) {
        this.outputSize = outputSize;
    }

    public ProcessedProfileImage process(byte[] original) {
        SourceFormat format = CODEC.detect(original);
        // 큰 사진은 필요한 크기의 두 배쯤만 남기고 건너뛰며 읽는다.
        BufferedImage source = CODEC.decode(original, format,
                (width, height) -> Math.min(width, height) / (outputSize * 2));
        boolean transparent = source.getTransparency() != Transparency.OPAQUE;

        BufferedImage square = cropToSquare(source, transparent);
        if (format == SourceFormat.JPEG) {
            square = ImageCodec.upright(square, ExifOrientation.read(original));
        }
        return transparent
                ? new ProcessedProfileImage(CODEC.encode(square, ImageCodec.PNG), ImageCodec.PNG)
                : new ProcessedProfileImage(CODEC.encode(square, ImageCodec.JPEG), ImageCodec.JPEG);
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

        int first = nextSize(side, target);
        BufferedImage current = ImageCodec.draw(source, x, y, side, side, first, first, type);
        while (current.getWidth() > target) {
            int size = current.getWidth();
            int next = nextSize(size, target);
            current = ImageCodec.draw(current, 0, 0, size, size, next, next, type);
        }
        return current;
    }

    private int nextSize(int current, int target) {
        return Math.max(target, current / 2);
    }
}
