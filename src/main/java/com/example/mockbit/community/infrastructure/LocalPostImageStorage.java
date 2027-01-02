package com.example.mockbit.community.infrastructure;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.PostImageProperties;
import com.example.mockbit.common.storage.LocalFileDirectory;
import com.example.mockbit.community.application.PostImageStorage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

/**
 * 글에 붙인 사진을 서버 디스크의 한 폴더에 둔다.
 */
@Slf4j
@Component
@EnableConfigurationProperties(PostImageProperties.class)
public class LocalPostImageStorage implements PostImageStorage {

    private final LocalFileDirectory directory;

    @Autowired
    public LocalPostImageStorage(PostImageProperties properties) {
        this(Path.of(properties.directory()));
    }

    public LocalPostImageStorage(Path directory) {
        this.directory = new LocalFileDirectory(directory);
    }

    @Override
    public void save(String fileName, byte[] content) {
        try {
            directory.save(fileName, content);
        } catch (IOException e) {
            log.error("글 사진을 저장하지 못했습니다. - File: {}", fileName, e);
            throw new MockBitException(MockbitErrorCode.POST_IMAGE_SAVE_FAILED);
        }
    }

    @Override
    public Optional<byte[]> load(String fileName) {
        try {
            return directory.load(fileName);
        } catch (IOException e) {
            log.warn("글 사진을 읽지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void delete(String fileName) {
        try {
            directory.delete(fileName);
        } catch (IOException | RuntimeException e) {
            log.warn("글 사진을 지우지 못했습니다. - File: {}, Error: {}", fileName, e.getMessage());
        }
    }
}
