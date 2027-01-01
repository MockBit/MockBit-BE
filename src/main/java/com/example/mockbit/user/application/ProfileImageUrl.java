package com.example.mockbit.user.application;

import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import com.example.mockbit.user.domain.User;

/**
 * 프로필 사진을 화면이 쓸 주소로 바꾼다. 사진이 없으면 null이고, 화면은 기본 프로필을 그린다.
 */
public final class ProfileImageUrl {

    public static final String PATH = "/api/profile-images/";
    /** 기본 프로필 그림의 배경 색상을 고르는 주소 항목 이름 */
    public static final String COLOR_PARAMETER = "color";

    private ProfileImageUrl() {
    }

    /**
     * 기본 프로필 그림에 배경 색상을 골라 두었으면 주소 뒤에 ?color=이름을 붙인다.
     * 지금은 고를 수 없게 된 색상이면 붙이지 않는다.
     */
    public static String of(User user) {
        if (user == null) {
            return null;
        }
        return DefaultProfileImage.ofFileName(user.getProfileImage())
                .map(image -> of(image, DefaultProfileColor.ofKey(user.getProfileColor()).orElse(null)))
                .orElseGet(() -> of(user.getProfileImage()));
    }

    /**
     * @param color 배경 색상. null이면 그림마다 정해 둔 배경의 주소다.
     */
    public static String of(DefaultProfileImage image, DefaultProfileColor color) {
        String url = PATH + image.fileName();
        return color == null ? url : url + "?" + COLOR_PARAMETER + "=" + color.key();
    }

    public static String of(String fileName) {
        return fileName == null || fileName.isBlank() ? null : PATH + fileName;
    }
}
