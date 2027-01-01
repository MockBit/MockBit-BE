package com.example.mockbit.user.application;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * 프로필 사진 테스트에 쓰는 그림 파일을 만든다.
 */
public final class ProfileImageTestFiles {

    public static final Color TOP_LEFT = Color.RED;
    public static final Color TOP_RIGHT = Color.GREEN;
    public static final Color BOTTOM_LEFT = Color.BLUE;
    public static final Color BOTTOM_RIGHT = Color.WHITE;

    private ProfileImageTestFiles() {
    }

    /** 네 귀퉁이 색이 서로 다른 그림. 돌아갔는지 알아볼 수 있다. */
    public static BufferedImage quadrants(int width, int height, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(TOP_LEFT);
        graphics.fillRect(0, 0, width / 2, height / 2);
        graphics.setColor(TOP_RIGHT);
        graphics.fillRect(width / 2, 0, width - width / 2, height / 2);
        graphics.setColor(BOTTOM_LEFT);
        graphics.fillRect(0, height / 2, width / 2, height - height / 2);
        graphics.setColor(BOTTOM_RIGHT);
        graphics.fillRect(width / 2, height / 2, width - width / 2, height - height / 2);
        graphics.dispose();
        return image;
    }

    public static byte[] jpeg(int width, int height) {
        return encode(quadrants(width, height, BufferedImage.TYPE_INT_RGB), "jpg");
    }

    public static byte[] png(int width, int height) {
        return encode(quadrants(width, height, BufferedImage.TYPE_INT_RGB), "png");
    }

    public static byte[] gif(int width, int height) {
        return encode(quadrants(width, height, BufferedImage.TYPE_INT_RGB), "gif");
    }

    /** 왼쪽 위 사분면이 투명한 PNG */
    public static byte[] transparentPng(int width, int height) {
        BufferedImage image = quadrants(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height / 2; y++) {
            for (int x = 0; x < width / 2; x++) {
                image.setRGB(x, y, 0x00000000);
            }
        }
        return encode(image, "png");
    }

    /**
     * 촬영 방향 값이 적힌 JPEG. JFIF 머리말 바로 뒤에 EXIF 조각을 끼워 넣는다.
     */
    public static byte[] jpegWithOrientation(int width, int height, int orientation, boolean littleEndian) {
        byte[] jpeg = jpeg(width, height);
        byte[] tiff = littleEndian
                ? new byte[]{'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, (byte) orientation, 0, 0, 0, 0, 0, 0, 0}
                : new byte[]{'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0};
        ByteArrayOutputStream segment = new ByteArrayOutputStream();
        int length = 2 + 6 + tiff.length;
        segment.write(0xFF);
        segment.write(0xE1);
        segment.write(length >> 8);
        segment.write(length & 0xFF);
        segment.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        segment.writeBytes(tiff);

        int insertAt = 2;
        if ((jpeg[2] & 0xFF) == 0xFF && (jpeg[3] & 0xFF) == 0xE0) {
            insertAt = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
        }
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        result.write(jpeg, 0, insertAt);
        result.writeBytes(segment.toByteArray());
        result.write(jpeg, insertAt, jpeg.length - insertAt);
        return result.toByteArray();
    }

    public static BufferedImage read(byte[] content) {
        try {
            return ImageIO.read(new ByteArrayInputStream(content));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] encode(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, bytes)) {
                throw new IllegalStateException(format + " 형식으로 쓸 수 없습니다.");
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
