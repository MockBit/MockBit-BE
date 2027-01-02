package com.example.mockbit.common.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * 서버 디스크의 한 폴더에 파일을 두고 읽고 지운다. 폴더 바로 아래의 파일만 다룬다.
 * 올린 사진을 디스크에 두는 저장소들이 함께 쓴다.
 */
public final class LocalFileDirectory {

    private final Path directory;

    public LocalFileDirectory(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /**
     * 임시 파일에 다 쓴 뒤 이름을 바꿔, 쓰다 만 파일이 읽히지 않게 한다. 폴더가 없으면 만든다.
     */
    public void save(String fileName, byte[] content) throws IOException {
        Path target = resolve(fileName);
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "upload-", ".tmp");
        try {
            Files.write(temp, content);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * @return 없는 파일이면 빈 값
     */
    public Optional<byte[]> load(String fileName) throws IOException {
        Path target = resolve(fileName);
        if (!Files.isRegularFile(target)) {
            return Optional.empty();
        }
        return Optional.of(Files.readAllBytes(target));
    }

    /** 없는 파일이어도 조용히 지나간다. */
    public void delete(String fileName) throws IOException {
        Files.deleteIfExists(resolve(fileName));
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
            throw new IllegalArgumentException("저장 폴더 밖의 경로입니다.");
        }
        return target;
    }
}
