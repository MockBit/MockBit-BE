package com.example.mockbit.community.application.response;

public record LikeAppResponse(
        boolean liked,
        long likeCount
) {
}
