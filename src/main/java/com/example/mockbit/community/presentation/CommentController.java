package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.CommentService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.request.CommentCreateAppRequest;
import com.example.mockbit.community.application.response.CommentAppResponse;
import com.example.mockbit.community.application.response.CommentPageAppResponse;
import com.example.mockbit.community.application.response.LikeAppResponse;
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
 * 댓글과 답글. 읽기는 로그인 없이 할 수 있고, 쓰기·지우기·좋아요는 로그인이 필요하다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/community")
public class CommentController {

    private final CommentService commentService;

    @GetMapping("/posts/{postId}/comments")
    public ResponseEntity<CommentPageAppResponse> comments(
            @PathVariable Long postId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long userId
    ) {
        return ResponseEntity.ok(commentService.getComments(userId, postId, PageQuery.of(cursor, size)));
    }

    @PostMapping("/posts/{postId}/comments")
    public ResponseEntity<CommentAppResponse> write(
            @Login Long userId,
            @PathVariable Long postId,
            @RequestBody CommentCreateAppRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(commentService.write(userId, postId, request));
    }

    @GetMapping("/comments/{commentId}/replies")
    public ResponseEntity<CommentPageAppResponse> replies(
            @PathVariable Long commentId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long userId
    ) {
        return ResponseEntity.ok(commentService.getReplies(userId, commentId, PageQuery.of(cursor, size)));
    }

    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<Void> delete(@Login Long userId, @PathVariable Long commentId) {
        commentService.delete(userId, commentId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/comments/{commentId}/like")
    public ResponseEntity<LikeAppResponse> like(@Login Long userId, @PathVariable Long commentId) {
        return ResponseEntity.ok(commentService.like(userId, commentId));
    }

    @DeleteMapping("/comments/{commentId}/like")
    public ResponseEntity<LikeAppResponse> unlike(@Login Long userId, @PathVariable Long commentId) {
        return ResponseEntity.ok(commentService.unlike(userId, commentId));
    }
}
