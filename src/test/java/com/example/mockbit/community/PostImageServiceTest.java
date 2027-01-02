package com.example.mockbit.community;

import com.example.mockbit.common.exception.ForbiddenException;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.PostImageProperties;
import com.example.mockbit.community.application.PostImageProcessor;
import com.example.mockbit.community.application.PostImageService;
import com.example.mockbit.community.application.PostImageService.PostImageFile;
import com.example.mockbit.community.application.PostImageStorage;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.StoredPostImage;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.request.PostImageUpload;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostAuthorAppResponse;
import com.example.mockbit.user.application.ProfileImageTestFiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.util.unit.DataSize;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PostImageServiceTest {

    private static final Long USER_ID = 1L;
    private static final int MAX_BYTES = 20_000;

    private PostService postService;
    private MemoryStorage storage;
    private PostImageService service;
    /** 파일 내용을 읽은 횟수 */
    private final AtomicInteger reads = new AtomicInteger();

    @BeforeEach
    void setUp() {
        postService = mock(PostService.class);
        storage = new MemoryStorage();
        PostImageProperties properties = new PostImageProperties("unused", DataSize.ofBytes(MAX_BYTES), 4, 100);
        service = new PostImageService(postService, new PostImageProcessor(properties), storage, properties);
        when(postService.write(eq(USER_ID), any(), anyList())).thenReturn(response());
    }

    private PostAppResponse response() {
        return new PostAppResponse(77L, "글", List.of(), "2026-12-31T03:00:00Z",
                new PostAuthorAppResponse(USER_ID, "앨리스", null), 0, 0, 0, false, false, true);
    }

    private PostImageUpload upload(byte[] content) {
        return new PostImageUpload(content.length, () -> {
            reads.incrementAndGet();
            return content;
        });
    }

    @SuppressWarnings("unchecked")
    private List<StoredPostImage> storedImages(String content) {
        ArgumentCaptor<List<StoredPostImage>> images = ArgumentCaptor.forClass(List.class);
        verify(postService).write(eq(USER_ID), eq(content), images.capture());
        return images.getValue();
    }

    @Test
    void 사진이_없으면_사진_없는_글로_쓴다() {
        when(postService.write(USER_ID, new PostCreateAppRequest("글만"))).thenReturn(response());

        service.writePost(USER_ID, "글만", List.of());

        verify(postService).write(USER_ID, new PostCreateAppRequest("글만"));
        verify(postService, never()).write(any(), any(), anyList());
        assertThat(storage.files).isEmpty();
    }

    @Test
    void 사진을_다시_만들어_저장하고_보낸_순서대로_글에_붙인다() {
        PostAppResponse result = service.writePost(USER_ID, "차트", List.of(
                upload(ProfileImageTestFiles.jpeg(400, 200)),
                upload(ProfileImageTestFiles.transparentPng(50, 80))));

        List<StoredPostImage> images = storedImages("차트");
        assertThat(images).hasSize(2);
        assertThat(images.get(0).fileName()).matches("[0-9a-f]{32}\\.jpg");
        assertThat(images.get(0).width()).isEqualTo(100);
        assertThat(images.get(0).height()).isEqualTo(50);
        assertThat(images.get(1).fileName()).matches("[0-9a-f]{32}\\.png");
        assertThat(images.get(1).width()).isEqualTo(50);
        assertThat(images.get(1).height()).isEqualTo(80);
        // 저장된 파일은 받은 파일 그대로가 아니라 다시 만든 사진이다.
        assertThat(storage.files.keySet()).containsExactly(images.get(0).fileName(), images.get(1).fileName());
        assertThat(ProfileImageTestFiles.read(storage.files.get(images.get(0).fileName())).getWidth()).isEqualTo(100);
        assertThat(result.id()).isEqualTo(77L);
    }

    @Test
    void 사진을_만들기_전에_글을_쓸_수_있는_사용자인지_확인한다() {
        doThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED))
                .when(postService).requireWritable(USER_ID);

        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(upload(ProfileImageTestFiles.jpeg(40, 40)))))
                .isInstanceOf(ForbiddenException.class);

        assertThat(reads).hasValue(0);
        assertThat(storage.files).isEmpty();
        verify(postService, never()).write(any(), any(), anyList());
    }

    @Test
    void 사진이_너무_많으면_하나도_읽지_않고_거부한다() {
        List<PostImageUpload> five = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            five.add(upload(ProfileImageTestFiles.jpeg(40, 40)));
        }

        assertThatThrownBy(() -> service.writePost(USER_ID, "글", five))
                .isInstanceOf(MockBitException.class)
                .hasMessage("사진은 4장까지 붙일 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TOO_MANY);

        assertThat(reads).hasValue(0);
        verifyNoInteractions(postService);
    }

    @Test
    void 비어_있거나_너무_큰_파일이_하나라도_있으면_하나도_읽지_않고_거부한다() {
        PostImageUpload fine = upload(ProfileImageTestFiles.jpeg(40, 40));

        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(fine, upload(new byte[0]))))
                .hasMessage("비어 있는 사진 파일이 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_EMPTY);
        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(fine, upload(new byte[MAX_BYTES + 1]))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TOO_LARGE);

        assertThat(reads).hasValue(0);
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(postService);
    }

    @Test
    void 너무_큰_파일의_오류에는_한도를_MB로_알려_준다() {
        PostImageProperties properties = new PostImageProperties("unused", DataSize.ofMegabytes(5), 4, 100);
        PostImageService fiveMegabytes = new PostImageService(postService, new PostImageProcessor(properties), storage, properties);
        PostImageUpload tooLarge = new PostImageUpload(DataSize.ofMegabytes(5).toBytes() + 1, () -> new byte[0]);

        assertThatThrownBy(() -> fiveMegabytes.writePost(USER_ID, "글", List.of(tooLarge)))
                .hasMessage("사진은 한 장에 5MB 이하만 올릴 수 있습니다.")
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TOO_LARGE);
    }

    @Test
    void 보낸_크기와_달리_실제_내용이_크면_거부한다() {
        PostImageUpload lying = new PostImageUpload(10, () -> new byte[MAX_BYTES + 1]);

        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(lying)))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TOO_LARGE);

        assertThat(storage.files).isEmpty();
    }

    @Test
    void 내용이_너무_길면_사진을_읽지_않고_거부한다() {
        assertThatThrownBy(() -> service.writePost(USER_ID, "가".repeat(501), List.of(upload(ProfileImageTestFiles.jpeg(40, 40)))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_CONTENT_TOO_LONG);

        assertThat(reads).hasValue(0);
        verifyNoInteractions(postService);
    }

    @Test
    void 사진만_있고_내용이_없어도_쓴다() {
        service.writePost(USER_ID, null, List.of(upload(ProfileImageTestFiles.jpeg(40, 40))));

        assertThat(storedImages(null)).hasSize(1);
    }

    @Test
    void 한_장이라도_사진이_아니면_앞서_저장한_파일을_지우고_글을_쓰지_않는다() {
        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(
                upload(ProfileImageTestFiles.jpeg(40, 40)),
                upload("<html>사진 아님</html>".getBytes()),
                upload(ProfileImageTestFiles.png(40, 40)))))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.POST_IMAGE_TYPE_NOT_SUPPORTED);

        assertThat(storage.saved).isEqualTo(1);
        assertThat(storage.files).isEmpty();
        // 잘못된 파일 뒤의 것은 읽지 않는다.
        assertThat(reads).hasValue(2);
        verify(postService, never()).write(any(), any(), anyList());
    }

    @Test
    void 글을_저장하지_못하면_저장한_사진_파일을_지운다() {
        when(postService.write(eq(USER_ID), any(), anyList()))
                .thenThrow(new ForbiddenException(MockbitErrorCode.COMMUNITY_SUSPENDED));

        assertThatThrownBy(() -> service.writePost(USER_ID, "글", List.of(
                upload(ProfileImageTestFiles.jpeg(40, 40)), upload(ProfileImageTestFiles.png(40, 40)))))
                .isInstanceOf(ForbiddenException.class);

        assertThat(storage.saved).isEqualTo(2);
        assertThat(storage.files).isEmpty();
    }

    @Test
    void 이_서비스가_만든_이름의_파일만_읽어_준다() {
        storage.save("0123456789abcdef0123456789abcdef.jpg", new byte[]{1});
        storage.save("0123456789abcdef0123456789abcdef.png", new byte[]{2});
        storage.save("notes.txt", new byte[]{3});

        assertThat(service.load("0123456789abcdef0123456789abcdef.jpg"))
                .get().extracting(PostImageFile::contentType).isEqualTo("image/jpeg");
        assertThat(service.load("0123456789abcdef0123456789abcdef.png"))
                .get().extracting(PostImageFile::contentType).isEqualTo("image/png");
        assertThat(service.load("ffffffffffffffffffffffffffffffff.jpg")).isEmpty();
        for (String name : new String[]{null, "", "notes.txt", "../0123456789abcdef0123456789abcdef.jpg",
                "0123456789ABCDEF0123456789ABCDEF.jpg", "0123456789abcdef0123456789abcdef.svg", "default-rat.svg"}) {
            assertThat(service.load(name)).isEmpty();
        }
    }

    /** 메모리에만 두는 저장소 */
    private static class MemoryStorage implements PostImageStorage {

        private final Map<String, byte[]> files = new LinkedHashMap<>();
        private int saved;

        @Override
        public void save(String fileName, byte[] content) {
            saved++;
            files.put(fileName, content);
        }

        @Override
        public Optional<byte[]> load(String fileName) {
            return Optional.ofNullable(files.get(fileName));
        }

        @Override
        public void delete(String fileName) {
            files.remove(fileName);
        }
    }
}
