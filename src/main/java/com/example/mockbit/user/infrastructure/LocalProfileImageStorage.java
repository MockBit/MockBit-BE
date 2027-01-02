package com.example.mockbit.user.infrastructure;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.ProfileImageProperties;
import com.example.mockbit.common.storage.LocalFileDirectory;
import com.example.mockbit.user.application.ProfileImageStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 프로필 사진을 서버 디스크의 한 폴더에 둔다.
 */
@Slf4j
@Component
public class LocalProfileImageStorage implements ProfileImageStorage {

    private final LocalFileDirectory directory;

    @Autowired
    public LocalProfileImageStorage(ProfileImageProperties properties) {
        this(Path.of(properties.directory()));
    }

    public LocalProfileImageStorage(Path directory) {
        this.directory = new LocalFileDirectory(directory);
    }

    @Override
    public void save(String fileName, byte[] content) {
        try {
            directory.save(fileName, content);
        } catch (IOException e) {
            log.error("프로필 사진을 저장하지 못했습니다. - File: {}", fileName, e);
            throw new MockBitException(MockbitErrorCode.PROFILE_IMAGE_SAVE_FAILED);
        }
    }

    @Override
    public Optional<byte[]> load(String fileName) {
        try {
            return directory.load(fileName);
        } catch (IOException e) {
            log.warn("프로필 사진을 읽지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void delete(String fileName) {
        try {
            directory.delete(fileName);
        } catch (IOException e) {
            log.warn("프로필 사진을 지우지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
        }
    }
}
