package com.example.mockbit.common.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * 프로필 사진 설정. 설정 파일에 값이 없으면 기본값을 쓴다.
 *
 * @param directory 사진 파일을 두는 폴더
 * @param maxSize   올릴 수 있는 파일의 최대 크기
 * @param size      저장할 때 맞추는 한 변의 최대 길이(픽셀). 사진은 정사각형으로 잘라 저장한다.
 */
@ConfigurationProperties("profile-image")
public record ProfileImageProperties(
        @DefaultValue("uploads/profile-images") String directory,
        @DefaultValue("5MB") DataSize maxSize,
        @DefaultValue("512") int size
) {
}
