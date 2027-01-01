package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;

/**
 * 글 목록의 정렬 방식.
 * <p>
 * 정렬 방식을 늘리려면(예: 인기순 POPULAR) 여기에 값을 추가하고, 그 값을 맡는 {@link PostFeedReader} 구현을 하나 만든다.
 * 다른 코드는 손대지 않아도 된다. 값은 있는데 구현이 없으면 조회할 때 잘못된 조건으로 거부한다.
 */
public enum PostSort {
    LATEST;

    public static PostSort from(String value) {
        if (value == null || value.isBlank()) {
            return LATEST;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }
}
