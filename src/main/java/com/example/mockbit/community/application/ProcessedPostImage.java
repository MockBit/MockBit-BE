package com.example.mockbit.community.application;

/**
 * 저장할 준비가 끝난 글 사진.
 *
 * @param extension 파일 확장자. jpg 또는 png
 * @param width     다시 만든 사진의 화소 너비
 * @param height    다시 만든 사진의 화소 높이
 */
public record ProcessedPostImage(byte[] content, String extension, int width, int height) {
}
