package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

/**
 * 글 목록에 담을 범위.
 */
public enum PostFeed {
    /** 모든 글 */
    ALL,
    /** 내가 팔로우한 사람의 글. 로그인이 필요하다. */
    FOLLOWING;

    public static PostFeed from(String value) {
        if (value == null || value.isBlank()) {
            return ALL;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }
}
