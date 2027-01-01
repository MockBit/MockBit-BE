package com.example.mockbit.user.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 기본 프로필 그림 뒤에 깔 수 있는 배경 색상. 고르지 않으면 그림마다 정해 둔 배경을 쓴다.
 * 색을 더하려면 여기에 한 줄을 더한다. 색을 빼면 그 색을 골랐던 사용자는 그림의 원래 배경으로 돌아간다.
 */
public enum DefaultProfileColor {

    SKY("sky", "하늘", "#CFE6FF"),
    MINT("mint", "민트", "#CFF1DF"),
    LIME("lime", "연두", "#E4F3C2"),
    LEMON("lemon", "레몬", "#FFF1B8"),
    APRICOT("apricot", "살구", "#FFDFC4"),
    PINK("pink", "분홍", "#FFD6E0"),
    LAVENDER("lavender", "라벤더", "#E3DAFF"),
    GRAY("gray", "회색", "#E4E7EC"),
    NAVY("navy", "남색", "#33416B"),
    CHARCOAL("charcoal", "먹색", "#3A3F4B");

    private final String key;
    private final String displayName;
    private final String hex;

    DefaultProfileColor(String key, String displayName, String hex) {
        this.key = key;
        this.displayName = displayName;
        this.hex = hex;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    /** #RRGGBB 모양의 색상 값 */
    public String hex() {
        return hex;
    }

    public static Optional<DefaultProfileColor> ofKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String normalized = key.strip();
        return Arrays.stream(values()).filter(color -> color.key.equals(normalized)).findFirst();
    }
}
