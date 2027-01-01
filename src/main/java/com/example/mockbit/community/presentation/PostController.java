package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostFeed;
import com.example.mockbit.community.application.PostReactionService;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.PostSort;
import com.example.mockbit.community.application.request.PostCreateAppRequest;
import com.example.mockbit.community.application.response.LikeAppResponse;
import com.example.mockbit.community.application.response.PostAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import com.example.mockbit.community.application.response.RepostAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 커뮤니티 글. 읽기는 로그인 없이 할 수 있고, 쓰기·지우기·좋아요·리포스트는 로그인이 필요하다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/community/posts")
public class PostController {

    private final PostService postService;
    private final PostReactionService postReactionService;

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

    @PostMapping
    public ResponseEntity<PostAppResponse> write(@Login Long userId, @RequestBody PostCreateAppRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(postService.write(userId, request));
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
