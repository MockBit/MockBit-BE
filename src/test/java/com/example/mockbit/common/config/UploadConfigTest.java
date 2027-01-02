package com.example.mockbit.common.config;

import com.example.mockbit.common.properties.PostImageProperties;
import com.example.mockbit.common.properties.ProfileImageProperties;
import jakarta.servlet.MultipartConfigElement;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import static org.assertj.core.api.Assertions.assertThat;

class UploadConfigTest {

    private static final long MB = 1024 * 1024;

    private MultipartConfigElement limits(int profileMb, int postMb, int postCount) {
        return new UploadConfig().multipartConfigElement(
                new ProfileImageProperties("unused", DataSize.ofMegabytes(profileMb), 512),
                new PostImageProperties("unused", DataSize.ofMegabytes(postMb), postCount, 1600));
    }

    @Test
    void 파일_하나는_사진_한도의_두_배까지_요청_전체는_글_사진_수만큼_받는다() {
        MultipartConfigElement limits = limits(5, 5, 4);

        assertThat(limits.getMaxFileSize()).isEqualTo(10 * MB);
        assertThat(limits.getMaxRequestSize()).isEqualTo(41 * MB);
    }

    @Test
    void 프로필_사진과_글_사진_가운데_큰_한도를_따른다() {
        assertThat(limits(5, 2, 4).getMaxFileSize()).isEqualTo(10 * MB);
        assertThat(limits(3, 8, 2).getMaxFileSize()).isEqualTo(16 * MB);
        assertThat(limits(3, 8, 2).getMaxRequestSize()).isEqualTo(33 * MB);
    }
}
