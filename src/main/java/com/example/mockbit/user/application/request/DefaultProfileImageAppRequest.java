package com.example.mockbit.user.application.request;

/**
 * @param key   고른 기본 프로필 사진의 이름
 * @param color 고른 배경 색상의 이름. 비워 보내면 그림마다 정해 둔 배경을 쓴다.
 */
public record DefaultProfileImageAppRequest(
        String key,
        String color
) {
}
