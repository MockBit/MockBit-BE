package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.market.domain.Market;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UpbitMarketCodeTest {

    @Test
    void 종목의_업비트_코드는_윈화_마켓이다() {
        assertThat(UpbitMarketCode.of(Market.BTC)).isEqualTo("KRW-BTC");
    }

    @Test
    void 업비트_코드로_종목을_찾는다() {
        assertThat(UpbitMarketCode.find("KRW-BTC")).contains(Market.BTC);
        assertThat(UpbitMarketCode.find("krw-btc")).contains(Market.BTC);
        assertThat(UpbitMarketCode.find("KRW-NOPE")).isEmpty();
        assertThat(UpbitMarketCode.find("BTC-KRW")).isEmpty();
        assertThat(UpbitMarketCode.find(null)).isEmpty();
    }

    @Test
    void 모든_종목의_코드를_겹치지_않게_준다() {
        assertThat(UpbitMarketCode.all()).hasSize(Market.values().length).doesNotHaveDuplicates();
    }
}
