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
    void 종목_기호는_상수_이름이다() {
        assertThat(Market.BTC.symbol()).isEqualTo("BTC");
        assertThat(Market.BTC.getKoreanName()).isEqualTo("비트코인");
    }
}
