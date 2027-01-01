package com.example.mockbit.user;

import com.example.mockbit.user.infrastructure.LocalProfileImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalProfileImageStorageTest {

    @TempDir
    Path root;

    private Path directory;
    private LocalProfileImageStorage storage;

    @BeforeEach
    void setUp() {
        directory = root.resolve("uploads").resolve("profile-images");
        storage = new LocalProfileImageStorage(directory);
    }

    @Test
    void 폴더가_없어도_만들어서_저장하고_다시_읽는다() throws IOException {
        storage.save("a.jpg", new byte[]{1, 2, 3});

        assertThat(storage.load("a.jpg")).contains(new byte[]{1, 2, 3});
        try (Stream<Path> files = Files.list(directory)) {
            assertThat(files.map(path -> path.getFileName().toString())).containsExactly("a.jpg");
        }
    }

    @Test
    void 없는_파일은_빈_값으로_답하고_지워도_문제없다() {
        assertThat(storage.load("none.jpg")).isEmpty();
        assertThatCode(() -> storage.delete("none.jpg")).doesNotThrowAnyException();
    }

    @Test
    void 지우면_더_읽히지_않는다() {
        storage.save("a.jpg", new byte[]{1});

        storage.delete("a.jpg");

        assertThat(storage.load("a.jpg")).isEmpty();
    }

    @Test
    void 폴더_밖을_가리키는_이름은_거부한다() throws IOException {
        Path outside = root.resolve("secret.txt");
        Files.writeString(outside, "secret");

        for (String name : new String[]{"../../secret.txt", "../secret.txt", "sub/a.jpg", "/etc/hosts", "", " ", ".", ".."}) {
            assertThatThrownBy(() -> storage.load(name)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.save(name, new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.delete(name)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(Files.readString(outside)).isEqualTo("secret");
    }
}
