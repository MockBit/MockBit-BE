package com.example.mockbit.community.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

/**
 * 목록을 이어서 읽기 위한 조건.
 *
 * @param cursor 앞 쪽 응답이 준 다음 위치. 처음이면 null. 뜻은 목록마다 다를 수 있어 화면은 받은 값을 그대로 돌려보낸다.
 * @param size   한 번에 읽을 개수
 */
public record PageQuery(String cursor, int size) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    public static PageQuery of(String cursor, String size) {
        String normalized = cursor == null || cursor.isBlank() ? null : cursor.trim();
        return new PageQuery(normalized, parseSize(size));
    }

    public static PageQuery first(int size) {
        return new PageQuery(null, size);
    }

    private static int parseSize(String size) {
        if (size == null || size.isBlank()) {
            return DEFAULT_SIZE;
        }
        try {
            int parsed = Integer.parseInt(size.trim());
            if (parsed < 1) {
                throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
            }
            return Math.min(parsed, MAX_SIZE);
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }

    /**
     * 번호가 큰 것부터 읽는 목록에서 커서를 '이 번호보다 작은 것부터'로 읽는다. 처음이면 가장 큰 번호부터다.
     */
    public long beforeId() {
        if (cursor == null) {
            return Long.MAX_VALUE;
        }
        try {
            long id = Long.parseLong(cursor);
            if (id < 1) {
                throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
            }
            return id;
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_FEED_CONDITION);
        }
    }

    /**
     * 번호가 작은 것부터 읽는 목록에서 커서를 '이 번호보다 큰 것부터'로 읽는다. 처음이면 맨 앞부터다.
     */
    public long afterId() {
        return cursor == null ? 0L : beforeId();
    }

    /**
     * 다음 쪽이 있는지 알기 위해 하나 더 읽는다.
     */
    public Pageable limitWithLookahead() {
        return PageRequest.of(0, size + 1);
    }
}
