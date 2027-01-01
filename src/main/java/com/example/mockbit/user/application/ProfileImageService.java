package com.example.mockbit.user.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.ProfileImageProperties;
import com.example.mockbit.user.application.response.MyInfoAppResponse;
import com.example.mockbit.user.domain.DefaultProfileColor;
import com.example.mockbit.user.domain.DefaultProfileImage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 프로필 사진 등록·변경·삭제와 조회.
 * 사진을 다시 만들고 파일을 쓰는 일은 DB 트랜잭션 밖에서 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@EnableConfigurationProperties(ProfileImageProperties.class)
public class ProfileImageService {

    /** 이 서비스가 만든 파일 이름만 읽어 준다. */
    private static final Pattern FILE_NAME = Pattern.compile("[0-9a-f]{32}\\.(jpg|png)");
    /** 기본 프로필 그림의 맨 앞에 놓인 배경 사각형의 색상. 배경 색상을 고르면 이 값을 바꿔 준다. */
    private static final Pattern BACKGROUND = Pattern.compile("^(<svg[^>]*>\\s*<rect[^>]*?\\sfill=\")#[0-9A-Fa-f]{6}(\")");

    private final UserService userService;
    private final ProfileImageProcessor processor;
    private final ProfileImageStorage storage;
    private final ProfileImageProperties properties;
    private final DefaultProfileImagePicker defaultProfileImagePicker;
    /** 기본 프로필 그림은 바뀌지 않으므로 한 번 읽은 내용을 기억해 둔다. */
    private final Map<DefaultProfileImage, byte[]> defaultImages = new ConcurrentHashMap<>();
    /** 배경 색상을 입힌 그림도 (그림 수 × 색상 수)만큼만 있으므로 함께 기억해 둔다. */
    private final Map<ColoredImage, byte[]> coloredImages = new ConcurrentHashMap<>();

    /**
     * 사진을 등록하거나 바꾼다. 새 사진이 저장된 뒤에 예전 사진 파일을 지운다.
     *
     * @param size    보낸 파일의 크기(바이트)
     * @param content 보낸 파일의 내용
     */
    public MyInfoAppResponse upload(Long userId, long size, byte[] content) {
        // 탈퇴한 사용자의 토큰이면 사진을 만들기 전에 걸러 낸다.
        userService.getMyInfo(userId);
        if (content == null || content.length == 0) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_EMPTY);
        }
        if (Math.max(size, content.length) > properties.maxSize().toBytes()) {
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_TOO_LARGE, properties.maxSize().toMegabytes());
        }

        ProcessedProfileImage image = processor.process(content);
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + image.extension();
        storage.save(fileName, image.content());

        String previous;
        try {
            previous = userService.changeProfileImage(userId, fileName);
        } catch (RuntimeException e) {
            storage.delete(fileName);
            throw e;
        }
        deleteUploaded(previous);
        log.info("프로필 사진을 바꿨습니다. - User: {}", userId);
        return userService.getMyInfo(userId);
    }

    /**
     * 기본 프로필(동물) 가운데 하나로 바꾼다. 올려 둔 사진이 있었으면 그 파일은 지운다.
     *
     * @param colorKey 배경 색상의 이름. 비어 있으면 그림마다 정해 둔 배경을 쓴다.
     */
    public MyInfoAppResponse chooseDefault(Long userId, String key, String colorKey) {
        DefaultProfileImage image = defaultProfileImagePicker.pick(key);
        DefaultProfileColor color = defaultProfileImagePicker.pickColor(colorKey);
        deleteUploaded(userService.changeDefaultProfileImage(userId, image, color));
        return userService.getMyInfo(userId);
    }

    /**
     * 사진을 지우고 기본 프로필로 돌아간다. 사진이 없었어도 성공으로 답한다.
     */
    public MyInfoAppResponse remove(Long userId) {
        deleteUploaded(userService.removeProfileImage(userId));
        return userService.getMyInfo(userId);
    }

    public Optional<ProfileImageFile> load(String fileName) {
        return load(fileName, null);
    }

    /**
     * @param colorKey 기본 프로필 그림에 입힐 배경 색상의 이름. 없거나 모르는 이름이면 그림마다 정해 둔 배경으로 준다.
     *                 사용자가 올린 사진에는 쓰이지 않는다.
     */
    public Optional<ProfileImageFile> load(String fileName, String colorKey) {
        Optional<DefaultProfileImage> defaultImage = DefaultProfileImage.ofFileName(fileName);
        if (defaultImage.isPresent()) {
            DefaultProfileImage image = defaultImage.get();
            byte[] content = DefaultProfileColor.ofKey(colorKey)
                    .map(color -> coloredImages.computeIfAbsent(new ColoredImage(image, color), this::paint))
                    .orElseGet(() -> original(image));
            return Optional.of(new ProfileImageFile(content, DefaultProfileImage.CONTENT_TYPE, false));
        }
        if (fileName == null || !FILE_NAME.matcher(fileName).matches()) {
            return Optional.empty();
        }
        return storage.load(fileName).map(content ->
                new ProfileImageFile(content, fileName.endsWith(".png") ? "image/png" : "image/jpeg", true));
    }

    /**
     * 사용자가 올린 사진 파일만 지운다. 기본 프로필은 모두가 함께 쓰는 그림이라 지우지 않는다.
     */
    private void deleteUploaded(String fileName) {
        if (fileName != null && !DefaultProfileImage.isDefault(fileName)) {
            storage.delete(fileName);
        }
    }

    private byte[] original(DefaultProfileImage image) {
        return defaultImages.computeIfAbsent(image, this::readDefault);
    }

    /**
     * 그림의 배경 사각형만 고른 색상으로 바꾼다.
     */
    private byte[] paint(ColoredImage target) {
        String svg = new String(original(target.image()), StandardCharsets.UTF_8);
        Matcher background = BACKGROUND.matcher(svg);
        if (!background.find()) {
            throw new IllegalStateException("기본 프로필 그림에서 배경을 찾지 못했습니다: " + target.image().resourcePath());
        }
        return background.replaceFirst("$1" + Matcher.quoteReplacement(target.color().hex()) + "$2")
                .getBytes(StandardCharsets.UTF_8);
    }

    private byte[] readDefault(DefaultProfileImage image) {
        try (InputStream in = new ClassPathResource(image.resourcePath()).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("기본 프로필 그림을 읽지 못했습니다: " + image.resourcePath(), e);
        }
    }

    private record ColoredImage(DefaultProfileImage image, DefaultProfileColor color) {
    }

    /**
     * @param contentType 응답에 쓸 형식 이름
     * @param immutable   같은 주소의 내용이 끝까지 바뀌지 않는지. 올린 사진은 바꿀 때마다 주소가 달라지므로 true다.
     */
    public record ProfileImageFile(byte[] content, String contentType, boolean immutable) {
    }
}
