package com.example.mockbit.user.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import org.springframework.stereotype.Component;

import java.util.Random;
import java.util.random.RandomGenerator;

/**
 * 기본 프로필 사진과 그 배경 색상을 고른다. 가입할 때 사진을 고르지 않았으면 아무거나 하나를 준다.
 */
@Component
public class DefaultProfileImagePicker {

    private final RandomGenerator random;

    public DefaultProfileImagePicker() {
        this(new Random());
    }

    public DefaultProfileImagePicker(RandomGenerator random) {
        this.random = random;
    }

    /**
     * @param key 고른 그림의 이름. 비어 있으면 무작위로 고른다.
     */
    public DefaultProfileImage pickOrRandom(String key) {
        if (key == null || key.isBlank()) {
            DefaultProfileImage[] images = DefaultProfileImage.values();
            return images[random.nextInt(images.length)];
        }
        return pick(key);
    }

    public DefaultProfileImage pick(String key) {
        return DefaultProfileImage.ofKey(key)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.DEFAULT_PROFILE_IMAGE_NOT_FOUND));
    }

    /**
     * @param key 고른 배경 색상의 이름
     * @return 고른 색상. 비워 보냈으면 고르지 않은 것으로 보고 null
     */
    public DefaultProfileColor pickColor(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return DefaultProfileColor.ofKey(key)
                .orElseThrow(() -> new MockBitException(MockbitErrorCode.DEFAULT_PROFILE_COLOR_NOT_FOUND));
    }
}
