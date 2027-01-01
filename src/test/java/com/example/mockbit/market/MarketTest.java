package com.example.mockbit.market;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketTest {

    @Test
    void 종목_기호가_없으면_기본_종목이다() {
        assertThat(Market.from(null)).isEqualTo(Market.DEFAULT);
        assertThat(Market.from(" ")).isEqualTo(Market.DEFAULT);
    }

    @Test
    void 종목_기호는_대소문자와_앞뒤_공백을_가리지_않는다() {
        assertThat(Market.from("btc")).isEqualTo(Market.BTC);
        assertThat(Market.from(" BTC ")).isEqualTo(Market.BTC);
    }

    @Test
    void 지원하지_않는_종목_요청은_거부한다() {
        assertThatThrownBy(() -> Market.from("NOPE"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.UNSUPPORTED_MARKET);
    }

    @Test
    void 모르는_기호를_찾으면_비어_있다() {
        assertThat(Market.find("NOPE")).isEmpty();
        assertThat(Market.find(null)).isEmpty();
        assertThat(Market.find("BTC")).contains(Market.BTC);
    }

    @Test
    void 업비트_마켓_코드로_종목을_찾는다() {
        assertThat(Market.findByUpbitCode("KRW-BTC")).contains(Market.BTC);
        assertThat(Market.findByUpbitCode("KRW-NOPE")).isEmpty();
        assertThat(Market.BTC.symbol()).isEqualTo("BTC");
    }

    @Test
    void 종목마다_업비트_마켓_코드가_다르다() {
        assertThat(Market.values()).extracting(Market::getUpbitCode).doesNotHaveDuplicates();
    }
}
