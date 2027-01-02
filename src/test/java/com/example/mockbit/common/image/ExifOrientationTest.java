package com.example.mockbit.common.image;

import com.example.mockbit.user.application.ProfileImageTestFiles;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class ExifOrientationTest {

    @Test
    void 촬영_방향_값을_읽는다() {
        for (int orientation = 1; orientation <= 8; orientation++) {
            assertThat(ExifOrientation.read(ProfileImageTestFiles.jpegWithOrientation(32, 32, orientation, false)))
                    .isEqualTo(orientation);
            assertThat(ExifOrientation.read(ProfileImageTestFiles.jpegWithOrientation(32, 32, orientation, true)))
                    .isEqualTo(orientation);
        }
    }

    @Test
    void 값이_없거나_범위를_벗어나면_돌리지_않는_것으로_본다() {
        assertThat(ExifOrientation.read(ProfileImageTestFiles.jpeg(32, 32))).isEqualTo(1);
        assertThat(ExifOrientation.read(ProfileImageTestFiles.jpegWithOrientation(32, 32, 0, false))).isEqualTo(1);
        assertThat(ExifOrientation.read(ProfileImageTestFiles.jpegWithOrientation(32, 32, 9, true))).isEqualTo(1);
    }

    @Test
    void 잘린_파일이나_엉뚱한_내용에도_예외_없이_답한다() {
        byte[] jpeg = ProfileImageTestFiles.jpegWithOrientation(32, 32, 6, false);
        for (int length = 0; length < 64; length++) {
            assertThat(ExifOrientation.read(Arrays.copyOf(jpeg, length))).isBetween(1, 8);
        }
        assertThat(ExifOrientation.read(new byte[0])).isEqualTo(1);
        assertThat(ExifOrientation.read(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0, 0})).isEqualTo(1);
        assertThat(ExifOrientation.read("not an image at all".getBytes())).isEqualTo(1);
    }
}
