package com.example.mockbit.common.config;

import com.example.mockbit.common.properties.PostImageProperties;
import com.example.mockbit.common.properties.ProfileImageProperties;
import jakarta.servlet.MultipartConfigElement;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.MultipartConfigFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

@Configuration
@EnableConfigurationProperties({ProfileImageProperties.class, PostImageProperties.class})
public class UploadConfig {

    /**
     * 파일 올리기 요청의 크기 한도.
     * 파일 하나는 사진 한도(프로필 사진과 글 사진 가운데 큰 쪽)의 두 배까지 끝까지 받아,
     * 한도를 조금 넘은 파일에는 알아볼 수 있는 오류로 답한다.
     * 요청 전체는 글 하나에 붙일 수 있는 사진 수만큼의 파일을 받을 수 있어야 한다. 그보다 큰 요청은 다 읽지 않고 끊는다.
     */
    @Bean
    public MultipartConfigElement multipartConfigElement(ProfileImageProperties profileImage, PostImageProperties postImage) {
        long fileLimit = Math.max(profileImage.maxSize().toBytes(), postImage.maxSize().toBytes()) * 2;
        long requestLimit = fileLimit * Math.max(1, postImage.maxCount()) + DataSize.ofMegabytes(1).toBytes();
        MultipartConfigFactory factory = new MultipartConfigFactory();
        factory.setMaxFileSize(DataSize.ofBytes(fileLimit));
        factory.setMaxRequestSize(DataSize.ofBytes(requestLimit));
        return factory.createMultipartConfig();
    }
}
