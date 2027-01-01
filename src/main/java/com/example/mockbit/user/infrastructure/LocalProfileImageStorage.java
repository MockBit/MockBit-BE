package com.example.mockbit.user.infrastructure;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.ProfileImageProperties;
import com.example.mockbit.user.application.ProfileImageStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * 프로필 사진을 서버 디스크의 한 폴더에 둔다.
 */
@Slf4j
@Component
public class LocalProfileImageStorage implements ProfileImageStorage {

    private final Path directory;

    @Autowired
    public LocalProfileImageStorage(ProfileImageProperties properties) {
        this(Path.of(properties.directory()));
    }

    public LocalProfileImageStorage(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /**
     * 임시 파일에 다 쓴 뒤 이름을 바꿔, 쓰다 만 파일이 읽히지 않게 한다.
     */
    @Override
    public void save(String fileName, byte[] content) {
        Path target = resolve(fileName);
        try {
            Files.createDirectories(directory);
            Path temp = Files.createTempFile(directory, "upload-", ".tmp");
            try {
                Files.write(temp, content);
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            log.error("프로필 사진을 저장하지 못했습니다. - File: {}", fileName, e);
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_SAVE_FAILED);
        }
    }

    @Override
    public Optional<byte[]> load(String fileName) {
        Path target = resolve(fileName);
        try {
            if (!Files.isRegularFile(target)) {
                return Optional.empty();
            }
            return Optional.of(Files.readAllBytes(target));
        } catch (IOException e) {
            log.warn("프로필 사진을 읽지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void delete(String fileName) {
        try {
            Files.deleteIfExists(resolve(fileName));
        } catch (IOException e) {
            log.warn("프로필 사진을 지우지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
        }
    }

    /**
     * 폴더 바로 아래의 파일만 가리킬 수 있다. 경로를 거슬러 올라가는 이름은 거부한다.
     */
    private Path resolve(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("파일 이름이 비어 있습니다.");
        }
        Path target = directory.resolve(fileName).normalize();
        if (!directory.equals(target.getParent())) {
            throw new IllegalArgumentException("프로필 사진 폴더 밖의 경로입니다.");
        }
        return target;
    }
}
