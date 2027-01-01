package com.example.mockbit.user.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 서비스가 미리 준비해 둔 기본 프로필 사진. 열두 띠 동물(자축인묘진사오미신유술해)이고 그 순서로 보여 준다.
 * 사용자가 올린 사진과 달리 파일을 저장하거나 지우지 않는다.
 * 새 그림을 더하려면 여기에 한 줄을 더하고 같은 이름의 SVG 파일을 RESOURCE_DIRECTORY에 넣는다.
 */
public enum DefaultProfileImage {

    RAT("rat", "쥐"),
    OX("ox", "소"),
    TIGER("tiger", "호랑이"),
    RABBIT("rabbit", "토끼"),
    DRAGON("dragon", "용"),
    SNAKE("snake", "뱀"),
    HORSE("horse", "말"),
    SHEEP("sheep", "양"),
    MONKEY("monkey", "원숭이"),
    ROOSTER("rooster", "닭"),
    DOG("dog", "개"),
    PIG("pig", "돼지");

    public static final String RESOURCE_DIRECTORY = "profile-images/default/";
    public static final String CONTENT_TYPE = "image/svg+xml";

    private static final String FILE_PREFIX = "default-";
    private static final String FILE_SUFFIX = ".svg";

    private final String key;
    private final String displayName;

    DefaultProfileImage(String key, String displayName) {
        this.key = key;
        this.displayName = displayName;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    /** 사용자의 프로필 사진 칸에 적는 이름. 올린 사진의 파일 이름과 겹치지 않는다. */
    public String fileName() {
        return FILE_PREFIX + key + FILE_SUFFIX;
    }

    public String resourcePath() {
        return RESOURCE_DIRECTORY + key + FILE_SUFFIX;
    }

    public static Optional<DefaultProfileImage> ofKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String normalized = key.strip();
        return Arrays.stream(values()).filter(image -> image.key.equals(normalized)).findFirst();
    }

    public static Optional<DefaultProfileImage> ofFileName(String fileName) {
        if (fileName == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(image -> image.fileName().equals(fileName)).findFirst();
    }

    public static boolean isDefault(String fileName) {
        return ofFileName(fileName).isPresent();
    }
}
