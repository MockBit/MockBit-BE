package com.example.mockbit.community.application;

/**
 * 저장소에 파일로 저장된 글 사진. 아직 어느 글의 것인지는 DB에 적히지 않았다.
 */
public record StoredPostImage(String fileName, int width, int height) {
}
