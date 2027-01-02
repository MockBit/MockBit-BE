package com.example.mockbit.community.application;

/**
 * 글에 붙인 사진을 화면이 쓸 주소로 바꾼다.
 */
public final class PostImageUrl {

    public static final String PATH = "/api/post-images/";

    private PostImageUrl() {
    }

    public static String of(String fileName) {
        return PATH + fileName;
    }
}
