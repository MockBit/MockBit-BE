package com.example.mockbit.market.presentation.stream;

import java.util.Arrays;
import java.util.Optional;

/**
 * 시세 웹소켓에서 구독할 수 있는 시세의 종류.
 */
public enum StreamChannel {
    TICKER("ticker"),
    TRADE("trade"),
    ORDER_BOOK("orderbook");

    private final String key;

    StreamChannel(String key) {
        this.key = key;
    }

    /** 화면과 주고받는 이름 */
    public String key() {
        return key;
    }

    public static Optional<StreamChannel> find(String key) {
        if (key == null) {
            return Optional.empty();
        }
        String trimmed = key.trim();
        return Arrays.stream(values())
                .filter(channel -> channel.key.equalsIgnoreCase(trimmed))
                .findFirst();
    }
}
