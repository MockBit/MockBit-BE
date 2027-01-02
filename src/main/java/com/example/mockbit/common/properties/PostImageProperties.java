package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * 커뮤니티 글에 붙이는 사진 설정. 설정 파일에 값이 없으면 기본값을 쓴다.
 *
 * @param directory 사진 파일을 두는 폴더
 * @param maxSize   올릴 수 있는 파일 하나의 최대 크기
 * @param maxCount  글 하나에 붙일 수 있는 사진 수
 * @param maxSide   저장할 때 맞추는 긴 변의 최대 길이(픽셀). 비율은 그대로 두고 줄인다.
 */
@ConfigurationProperties("post-image")
public record PostImageProperties(
        @DefaultValue("uploads/post-images") String directory,
        @DefaultValue("5MB") DataSize maxSize,
        @DefaultValue("4") int maxCount,
        @DefaultValue("1600") int maxSide
) {
}
