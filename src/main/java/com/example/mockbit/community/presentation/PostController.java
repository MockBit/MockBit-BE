package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostFeed;
import com.example.mockbit.community.application.PostImageService;
import com.example.mockbit.community.application.PostReactionService;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.request.PostImageUpload;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.application.response.RepostAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * 커뮤니티 글. 읽기는 로그인 없이 할 수 있고, 쓰기·지우기·좋아요·리포스트는 로그인이 필요하다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/community/posts")
public class PostController {

    private final PostService postService;
    private final PostReactionService postReactionService;
    private final PostImageService postImageService;

    @GetMapping
    public ResponseEntity<PostPageAppResponse> feed(
            @RequestParam(required = false) String feed,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long userId
    ) {
        return ResponseEntity.ok(
                postService.getFeed(userId, PostFeed.from(feed), PostSort.from(sort), PageQuery.of(cursor, size)));
    }

    @GetMapping("/{postId}")
    public ResponseEntity<PostAppResponse> post(@PathVariable Long postId, @Login(required = false) Long userId) {
        return ResponseEntity.ok(postService.get(userId, postId));
    }

    /**
     * 사진 없는 글. JSON으로 내용만 보낸다.
     */
    @PostMapping
    public ResponseEntity<PostAppResponse> write(@Login Long userId, @RequestBody PostCreateAppRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(postService.write(userId, request));
    }

    /**
     * 사진을 붙일 수 있는 글. multipart/form-data로 보낸다.
     *
     * @param content 글 내용(텍스트 항목). 사진이 있으면 비워도 된다.
     * @param images  사진 파일 항목. 같은 이름으로 여러 개를 보내면 보낸 순서대로 보여 준다. 없으면 사진 없는 글이다.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PostAppResponse> writeWithImages(
            @Login Long userId,
            @RequestParam(value = "content", required = false) String content,
            @RequestPart(value = "images", required = false) List<MultipartFile> images
    ) {
        List<PostImageUpload> uploads = images == null ? List.of()
                : images.stream().map(file -> new PostImageUpload(file.getSize(), () -> read(file))).toList();
        return ResponseEntity.status(HttpStatus.CREATED).body(postImageService.writePost(userId, content, uploads));
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DeleteMapping("/{postId}")
    public ResponseEntity<Void> delete(@Login Long userId, @PathVariable Long postId) {
        postService.delete(userId, postId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{postId}/like")
    public ResponseEntity<LikeAppResponse> like(@Login Long userId, @PathVariable Long postId) {
        return ResponseEntity.ok(postReactionService.like(userId, postId));
    }

    @DeleteMapping("/{postId}/like")
    public ResponseEntity<LikeAppResponse> unlike(@Login Long userId, @PathVariable Long postId) {
        return ResponseEntity.ok(postReactionService.unlike(userId, postId));
    }

    @PutMapping("/{postId}/repost")
    public ResponseEntity<RepostAppResponse> repost(@Login Long userId, @PathVariable Long postId) {
        return ResponseEntity.ok(postReactionService.repost(userId, postId));
    }

    @DeleteMapping("/{postId}/repost")
    public ResponseEntity<RepostAppResponse> undoRepost(@Login Long userId, @PathVariable Long postId) {
        return ResponseEntity.ok(postReactionService.undoRepost(userId, postId));
    }
}
