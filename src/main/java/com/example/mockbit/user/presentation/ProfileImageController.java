package com.example.mockbit.user.presentation;

import com.example.mockbit.user.application.ProfileImageService;
import com.example.mockbit.user.application.ProfileImageUrl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequiredArgsConstructor
public class ProfileImageController {

    private final ProfileImageService profileImageService;

    /**
     * 프로필 사진 파일. 로그인 없이 볼 수 있다.
     * 올린 사진은 바꾸면 파일 이름도 바뀌므로 브라우저가 오래 보관해도 된다.
     * 기본 프로필 그림은 같은 주소로 그림을 고칠 수 있어 하루만 보관하게 한다.
     *
     * @param color 기본 프로필 그림에 입힐 배경 색상의 이름. 없거나 모르는 이름이면 그림마다 정해 둔 배경으로 준다.
     */
    @GetMapping(ProfileImageUrl.PATH + "{fileName}")
    public ResponseEntity<byte[]> profileImage(
            @PathVariable String fileName,
            @RequestParam(name = ProfileImageUrl.COLOR_PARAMETER, required = false) String color
    ) {
        return profileImageService.load(fileName, color)
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        .cacheControl(file.immutable()
                                ? CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable()
                                : CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                        .header("X-Content-Type-Options", "nosniff")
                        .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; sandbox")
                        .body(file.content()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
