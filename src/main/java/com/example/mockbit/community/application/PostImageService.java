package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.properties.PostImageProperties;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.request.PostImageUpload;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.domain.Post;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 사진이 붙은 글 쓰기와 글 사진 조회.
 * 사진을 다시 만들고 파일을 쓰는 일은 DB 트랜잭션 밖에서 한다.
 */
@Service
@Slf4j
@RequiredArgsConstructor
@EnableConfigurationProperties(PostImageProperties.class)
public class PostImageService {

    /** 이 서비스가 만든 파일 이름만 읽어 준다. */
    private static final Pattern FILE_NAME = Pattern.compile("[0-9a-f]{32}\\.(jpg|png)");

    private final PostService postService;
    private final PostImageProcessor processor;
    private final PostImageStorage storage;
    private final PostImageProperties properties;

    /**
     * 글을 쓴다. 사진이 한 장이라도 조건에 맞지 않으면 글도 사진도 남기지 않는다.
     *
     * @param uploads 붙일 사진. 이 순서대로 보여 준다. 비어 있으면 사진 없는 글이다.
     */
    public PostAppResponse writePost(Long userId, String content, List<PostImageUpload> uploads) {
        if (uploads.isEmpty()) {
            return postService.write(userId, new PostCreateAppRequest(content));
        }
        // 사진을 만들기 전에, 값만 보고 알 수 있는 잘못과 글을 쓸 수 없는 사용자를 먼저 걸러 낸다.
        Post.normalized(content, true);
        validate(uploads);
        postService.requireWritable(userId);

        List<StoredPostImage> stored = store(uploads);
        try {
            PostAppResponse response = postService.write(userId, content, stored);
            log.info("사진이 붙은 글을 썼습니다. - User: {}, Post: {}, 사진: {}장", userId, response.id(), stored.size());
            return response;
        } catch (RuntimeException e) {
            discard(stored);
            throw e;
        }
    }

    public Optional<PostImageFile> load(String fileName) {
        if (fileName == null || !FILE_NAME.matcher(fileName).matches()) {
            return Optional.empty();
        }
        return storage.load(fileName).map(content ->
                new PostImageFile(content, fileName.endsWith(".png") ? "image/png" : "image/jpeg"));
    }

    private void validate(List<PostImageUpload> uploads) {
        if (uploads.size() > properties.maxCount()) {
            throw new MockBitException(MockbitErrorCode.POST_IMAGE_TOO_MANY, properties.maxCount());
        }
        uploads.forEach(upload -> validateSize(upload.size()));
    }

    private void validateSize(long size) {
        if (size <= 0) {
            throw new MockBitException(MockbitErrorCode.POST_IMAGE_EMPTY);
        }
        if (size > properties.maxSize().toBytes()) {
            throw new MockBitException(MockbitErrorCode.POST_IMAGE_TOO_LARGE, properties.maxSize().toMegabytes());
        }
    }

    /**
     * 한 장씩 읽어 다시 만들고 저장한다. 도중에 실패하면 그때까지 저장한 파일을 지운다.
     */
    private List<StoredPostImage> store(List<PostImageUpload> uploads) {
        List<StoredPostImage> stored = new ArrayList<>();
        try {
            for (PostImageUpload upload : uploads) {
                byte[] content = upload.content().get();
                validateSize(content == null ? 0 : content.length);
                ProcessedPostImage image = processor.process(content);
                String fileName = UUID.randomUUID().toString().replace("-", "") + "." + image.extension();
                storage.save(fileName, image.content());
                stored.add(new StoredPostImage(fileName, image.width(), image.height()));
            }
            return stored;
        } catch (RuntimeException e) {
            discard(stored);
            throw e;
        }
    }

    private void discard(List<StoredPostImage> stored) {
        stored.forEach(image -> storage.delete(image.fileName()));
    }

    /**
     * @param contentType 응답에 쓸 형식 이름
     */
    public record PostImageFile(byte[] content, String contentType) {
    }
}
