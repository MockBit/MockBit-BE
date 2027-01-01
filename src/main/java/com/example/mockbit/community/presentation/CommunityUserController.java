package com.example.mockbit.community.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.community.application.CommunityProfileService;
import com.example.mockbit.community.application.FollowService;
import com.example.mockbit.community.application.PageQuery;
import com.example.mockbit.community.application.PostService;
import com.example.mockbit.community.application.response.CommunityProfileAppResponse;
import com.example.mockbit.community.application.response.CommunityUserPageAppResponse;
import com.example.mockbit.community.application.response.FollowAppResponse;
import com.example.mockbit.community.application.response.PostPageAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 커뮤니티의 사용자 프로필과 팔로우. 보기는 로그인 없이 할 수 있고, 팔로우와 취소는 로그인이 필요하다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/community/users/{userId}")
public class CommunityUserController {

    private final CommunityProfileService communityProfileService;
    private final PostService postService;
    private final FollowService followService;

    @GetMapping
    public ResponseEntity<CommunityProfileAppResponse> profile(
            @PathVariable Long userId,
            @Login(required = false) Long viewerId
    ) {
        return ResponseEntity.ok(communityProfileService.getProfile(viewerId, userId));
    }

    @GetMapping("/posts")
    public ResponseEntity<PostPageAppResponse> posts(
            @PathVariable Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long viewerId
    ) {
        return ResponseEntity.ok(postService.getPostsWrittenBy(viewerId, userId, PageQuery.of(cursor, size)));
    }

    @GetMapping("/reposts")
    public ResponseEntity<PostPageAppResponse> reposts(
            @PathVariable Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long viewerId
    ) {
        return ResponseEntity.ok(postService.getPostsRepostedBy(viewerId, userId, PageQuery.of(cursor, size)));
    }

    @PutMapping("/follow")
    public ResponseEntity<FollowAppResponse> follow(@Login Long viewerId, @PathVariable Long userId) {
        return ResponseEntity.ok(followService.follow(viewerId, userId));
    }

    @DeleteMapping("/follow")
    public ResponseEntity<FollowAppResponse> unfollow(@Login Long viewerId, @PathVariable Long userId) {
        return ResponseEntity.ok(followService.unfollow(viewerId, userId));
    }

    @GetMapping("/followers")
    public ResponseEntity<CommunityUserPageAppResponse> followers(
            @PathVariable Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long viewerId
    ) {
        return ResponseEntity.ok(followService.getFollowers(viewerId, userId, PageQuery.of(cursor, size)));
    }

    @GetMapping("/following")
    public ResponseEntity<CommunityUserPageAppResponse> following(
            @PathVariable Long userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String size,
            @Login(required = false) Long viewerId
    ) {
        return ResponseEntity.ok(followService.getFollowings(viewerId, userId, PageQuery.of(cursor, size)));
    }
}
