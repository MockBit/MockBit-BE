package com.example.mockbit.community.presentation;

import com.example.mockbit.community.application.PostImageService;
import com.example.mockbit.community.application.PostImageUrl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequiredArgsConstructor
public class PostImageController {

    private final PostImageService postImageService;

    /**
     * 글에 붙인 사진 파일. 로그인 없이 볼 수 있다.
     * 같은 주소의 내용은 바뀌지 않으므로 브라우저가 오래 보관해도 된다.
     */
    @GetMapping(PostImageUrl.PATH + "{fileName}")
    public ResponseEntity<byte[]> postImage(@PathVariable String fileName) {
        return postImageService.load(fileName)
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                        .header("X-Content-Type-Options", "nosniff")
                        .header("Content-Security-Policy", "default-src 'none'; sandbox")
                        .body(file.content()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
