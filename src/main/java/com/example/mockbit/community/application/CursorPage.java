package com.example.mockbit.community.application;

import java.util.List;
import java.util.function.Function;

/**
 * 목록의 한 쪽.
 *
 * @param nextCursor 다음 쪽을 읽을 때 보낼 값. 마지막 쪽이면 null
 */
public record CursorPage<T>(List<T> items, String nextCursor) {

    /**
     * 번호가 큰 것부터 읽은 줄들을 한 쪽으로 자른다.
     *
     * @param rows size보다 하나 더 읽어 온 줄들. 하나가 더 있으면 다음 쪽이 있다는 뜻이다.
     * @param idOf 줄의 번호. 마지막 줄의 번호가 다음 커서가 된다.
     */
    public static <T> CursorPage<T> of(List<T> rows, int size, Function<T, Long> idOf) {
        if (rows.size() <= size) {
            return new CursorPage<>(List.copyOf(rows), null);
        }
        List<T> items = List.copyOf(rows.subList(0, size));
        return new CursorPage<>(items, String.valueOf(idOf.apply(items.get(size - 1))));
    }
}
