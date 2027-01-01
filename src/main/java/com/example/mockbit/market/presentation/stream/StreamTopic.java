package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.market.domain.Market;

/**
 * 구독 단위: 한 종목의 한 가지 시세.
 */
record StreamTopic(Market market, StreamChannel channel) {
}
