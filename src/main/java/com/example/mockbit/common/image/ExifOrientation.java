package com.example.mockbit.common.image;

/**
 * JPEG 파일에 적힌 촬영 방향(EXIF Orientation, 1~8)을 읽는다.
 * 휴대폰 사진은 픽셀을 돌리지 않고 이 값만 적어 두는 경우가 많아, 다시 저장할 때 이 값대로 돌려 줘야 한다.
 */
public final class ExifOrientation {

    public static final int NORMAL = 1;

    private static final int MARKER_APP1 = 0xE1;
    private static final int MARKER_START_OF_SCAN = 0xDA;
    private static final int MARKER_END_OF_IMAGE = 0xD9;
    private static final int TAG_ORIENTATION = 0x0112;
    private static final int IFD_ENTRY_SIZE = 12;

    private ExifOrientation() {
    }

    /**
     * @return 1~8. 값이 없거나 읽을 수 없으면 1(돌리지 않음)
     */
    public static int read(byte[] jpeg) {
        try {
            return find(jpeg);
        } catch (RuntimeException e) {
            return NORMAL;
        }
    }

    private static int find(byte[] data) {
        int position = 2;
        while (position + 4 <= data.length) {
            if (unsigned(data, position) != 0xFF) {
                return NORMAL;
            }
            int marker = unsigned(data, position + 1);
            if (marker == 0xFF) {
                position++;
                continue;
            }
            if (marker == MARKER_START_OF_SCAN || marker == MARKER_END_OF_IMAGE) {
                return NORMAL;
            }
            int length = uint16(data, position + 2, false);
            if (length < 2) {
                return NORMAL;
            }
            int segmentEnd = Math.min(position + 2 + length, data.length);
            if (marker == MARKER_APP1 && hasExifHeader(data, position + 4, segmentEnd)) {
                return readFromTiff(data, position + 10, segmentEnd);
            }
            position += 2 + length;
        }
        return NORMAL;
    }

    private static boolean hasExifHeader(byte[] data, int start, int end) {
        return start + 6 <= end
                && data[start] == 'E' && data[start + 1] == 'x' && data[start + 2] == 'i' && data[start + 3] == 'f'
                && data[start + 4] == 0 && data[start + 5] == 0;
    }

    private static int readFromTiff(byte[] data, int tiff, int end) {
        if (tiff + 8 > end) {
            return NORMAL;
        }
        boolean littleEndian;
        if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return NORMAL;
        }
        if (uint16(data, tiff + 2, littleEndian) != 42) {
            return NORMAL;
        }
        long directoryOffset = uint32(data, tiff + 4, littleEndian);
        if (directoryOffset < 8 || tiff + directoryOffset + 2 > end) {
            return NORMAL;
        }
        int directory = (int) (tiff + directoryOffset);
        int entryCount = uint16(data, directory, littleEndian);
        for (int i = 0; i < entryCount; i++) {
            int entry = directory + 2 + i * IFD_ENTRY_SIZE;
            if (entry + IFD_ENTRY_SIZE > end) {
                return NORMAL;
            }
            if (uint16(data, entry, littleEndian) == TAG_ORIENTATION) {
                int value = uint16(data, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : NORMAL;
            }
        }
        return NORMAL;
    }

    private static int unsigned(byte[] data, int index) {
        return data[index] & 0xFF;
    }

    private static int uint16(byte[] data, int index, boolean littleEndian) {
        int first = unsigned(data, index);
        int second = unsigned(data, index + 1);
        return littleEndian ? (second << 8) | first : (first << 8) | second;
    }

    private static long uint32(byte[] data, int index, boolean littleEndian) {
        long low = uint16(data, littleEndian ? index : index + 2, littleEndian);
        long high = uint16(data, littleEndian ? index + 2 : index, littleEndian);
        return (high << 16) | low;
    }
}
