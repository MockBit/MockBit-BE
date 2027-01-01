package com.example.mockbit.user.application;

/**
 * 저장할 준비가 끝난 프로필 사진.
 *
 * @param extension 파일 확장자. jpg 또는 png
 */
public record ProcessedProfileImage(byte[] content, String extension) {
}
