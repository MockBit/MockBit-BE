package com.example.mockbit.common.image;

import java.util.Optional;

/**
 * 받는 사진 형식. 파일의 첫 바이트들로 가려낸다.
 */
public enum SourceFormat {
    JPEG("jpeg"),
    PNG("png"),
    GIF("gif");

    private static final int[] PNG_SIGNATURE = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};

    final String formatName;

    SourceFormat(String formatName) {
        this.formatName = formatName;
    }

    /**
     * @return 받는 형식이 아니면 빈 값
     */
    public static Optional<SourceFormat> detect(byte[] content) {
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
            return Optional.of(JPEG);
        }
        if (startsWith(content, PNG_SIGNATURE)) {
            return Optional.of(PNG);
        }
        if (startsWith(content, 'G', 'I', 'F', '8', '7', 'a') || startsWith(content, 'G', 'I', 'F', '8', '9', 'a')) {
            return Optional.of(GIF);
        }
        return Optional.empty();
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
