package com.example.mockbit.community.application.response;

import com.example.mockbit.community.application.PostImageUrl;
import com.example.mockbit.community.domain.PostImage;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 글에 붙은 사진 한 장.
 *
 * @param url    사진 주소. 로그인 없이 받을 수 있다.
 * @param width  저장된 사진의 화소 너비. 화면이 사진을 받기 전에 자리를 잡는 데 쓴다.
 * @param height 저장된 사진의 화소 높이
 */
public record PostImageAppResponse(String url, int width, int height) {

    public static PostImageAppResponse of(PostImage image) {
        return new PostImageAppResponse(PostImageUrl.of(image.getFileName()), image.getWidth(), image.getHeight());
    }

    /**
     * 글 번호별로 묶는다. 주어진 순서(글마다 붙인 순서)를 그대로 지킨다.
     */
    public static Map<Long, List<PostImageAppResponse>> byPost(List<PostImage> images) {
        return images.stream().collect(Collectors.groupingBy(
                PostImage::getPostId,
                Collectors.mapping(PostImageAppResponse::of, Collectors.toList())));
    }
}
