package com.example.mockbit.community;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.infrastructure.LocalPostImageStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalPostImageStorageTest {

    @TempDir
    Path root;

    @Test
    void 폴더가_없어도_만들어서_저장하고_다시_읽고_지운다() throws IOException {
        Path directory = root.resolve("uploads").resolve("post-images");
        LocalPostImageStorage storage = new LocalPostImageStorage(directory);

        storage.save("a.jpg", new byte[]{1, 2, 3});
        storage.save("b.png", new byte[]{4});
        storage.save("c.jpg", new byte[]{5});

        assertThat(storage.load("a.jpg")).contains(new byte[]{1, 2, 3});
        try (Stream<Path> files = Files.list(directory)) {
            assertThat(files.map(path -> path.getFileName().toString())).containsExactlyInAnyOrder("a.jpg", "b.png", "c.jpg");
        }

        storage.deleteAll(List.of("a.jpg", "none.jpg", "b.png"));

        assertThat(storage.load("a.jpg")).isEmpty();
        assertThat(storage.load("b.png")).isEmpty();
        assertThat(storage.load("c.jpg")).contains(new byte[]{5});
    }

    @Test
    void 폴더_밖을_가리키는_이름으로는_읽거나_쓰거나_지울_수_없다() throws IOException {
        LocalPostImageStorage storage = new LocalPostImageStorage(root.resolve("post-images"));
        Path outside = root.resolve("secret.txt");
        Files.writeString(outside, "secret");

        for (String name : new String[]{"../secret.txt", "sub/a.jpg", "/etc/hosts", "", ".."}) {
            assertThatThrownBy(() -> storage.load(name)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.save(name, new byte[]{1})).isInstanceOf(IllegalArgumentException.class);
            // 여러 파일을 지우는 도중에 멈추지 않도록, 지울 때는 조용히 지나간다.
            assertThatCode(() -> storage.delete(name)).doesNotThrowAnyException();
        }
        assertThat(Files.readString(outside)).isEqualTo("secret");
    }

    @Test
    void 저장하지_못하면_글_사진_오류로_알린다() throws IOException {
        // 폴더 자리에 파일이 있어 폴더를 만들 수 없다.
        Path blocked = root.resolve("blocked");
        Files.writeString(blocked, "파일");
        LocalPostImageStorage storage = new LocalPostImageStorage(blocked.resolve("post-images"));

        assertThatThrownBy(() -> storage.save("a.jpg", new byte[]{1}))
                .hasMessage("사진을 저장하지 못했습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_SAVE_FAILED);
    }
}
