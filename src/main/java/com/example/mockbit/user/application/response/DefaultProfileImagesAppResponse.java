package com.example.mockbit.user.application.response;

import com.example.mockbit.user.application.ProfileImageUrl;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;

import java.util.Arrays;
import java.util.List;

/**
 * 고를 수 있는 기본 프로필 사진과 배경 색상 목록.
 * 그림 주소 뒤에 ?color=색상 이름을 붙이면 그 배경으로 칠한 그림을 받는다.
 */
public record DefaultProfileImagesAppResponse(List<Item> images, List<Color> colors) {

    /**
     * @param key      가입하거나 프로필을 바꿀 때 보낼 이름
     * @param name     화면에 보일 이름
     * @param imageUrl 그림 주소
     */
    public record Item(String key, String name, String imageUrl) {
    }

    /**
     * @param key  가입하거나 프로필을 바꿀 때 보낼 이름
     * @param name 화면에 보일 이름
     * @param hex  #RRGGBB 모양의 색상 값
     */
    public record Color(String key, String name, String hex) {
    }

    public static DefaultProfileImagesAppResponse all() {
        return new DefaultProfileImagesAppResponse(
                Arrays.stream(DefaultProfileImage.values())
                        .map(image -> new Item(image.key(), image.displayName(), ProfileImageUrl.of(image, null)))
                        .toList(),
                Arrays.stream(DefaultProfileColor.values())
                        .map(color -> new Color(color.key(), color.displayName(), color.hex()))
                        .toList());
    }
}
