package com.example.mockbit.common;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.common.infrastructure.redis.RedisService;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.support.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PriceStoreTest {

    private static final Instant START = Instant.parse("2027-01-01T09:00:00Z");
    private static final BigDecimal PRICE = new BigDecimal("68475000");

    private final Map<String, String> redis = new HashMap<>();
    private final MutableClock clock = new MutableClock(START);
    private PriceStore priceStore;

    @BeforeEach
    void setUp() {
        RedisService redisService = mock(RedisService.class);
        doAnswer(invocation -> redis.put(invocation.getArgument(0), invocation.getArgument(1)))
                .when(redisService).saveData(anyString(), anyString());
        when(redisService.getData(anyString())).thenAnswer(invocation -> redis.get(invocation.<String>getArgument(0)));
        priceStore = new PriceStore(redisService, clock);
    }

    private void assertRefused(MockbitErrorCode expected) {
        assertThatThrownBy(() -> priceStore.getCurrentPrice(Market.BTC))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(expected);
    }

    @Test
    void 방금_받은_가격은_현재가로_쓴다() {
        priceStore.save(Market.BTC, PRICE, clock.instant());

        assertThat(priceStore.getCurrentPrice(Market.BTC)).isEqualByComparingTo(PRICE);
    }

    @Test
    void 가격과_함께_받은_시각을_저장한다() {
        priceStore.save(Market.BTC, PRICE, START);

        assertThat(redis).containsEntry("current-price:BTC", "68475000")
                .containsEntry("current-price-time:BTC", String.valueOf(START.toEpochMilli()));
    }

    @Test
    void 받은_지_20초까지는_현재가로_쓴다() {
        priceStore.save(Market.BTC, PRICE, clock.instant());
        clock.advance(PriceStore.MAX_AGE);

        assertThat(priceStore.getCurrentPrice(Market.BTC)).isEqualByComparingTo(PRICE);
    }

    @Test
    void 시세가_끊겨_가격이_오래되면_현재가로_쓰지_않는다() {
        // 시세 연결이 끊긴 채 15시간이 지난 가격으로 시장가 주문이 체결된 적이 있다.
        priceStore.save(Market.BTC, PRICE, clock.instant());
        clock.advance(PriceStore.MAX_AGE.plusMillis(1));

        assertRefused(MockbitErrorCode.PRICE_FEED_DELAYED);
    }

    @Test
    void 시세가_다시_오면_다시_현재가로_쓴다() {
        priceStore.save(Market.BTC, PRICE, clock.instant());
        clock.advance(Duration.ofHours(15));
        assertRefused(MockbitErrorCode.PRICE_FEED_DELAYED);

        priceStore.save(Market.BTC, new BigDecimal("66883000"), clock.instant());

        assertThat(priceStore.getCurrentPrice(Market.BTC)).isEqualByComparingTo("66883000");
    }

    @Test
    void 밀려_있다가_늦게_처리된_시세는_받은_시각이_오래됐으면_현재가로_쓰지_않는다() {
        priceStore.save(Market.BTC, PRICE, clock.instant().minus(Duration.ofMinutes(5)));

        assertRefused(MockbitErrorCode.PRICE_FEED_DELAYED);
    }

    @Test
    void 받은_시각을_모르는_가격은_현재가로_쓰지_않는다() {
        // 받은 시각을 저장하기 전의 서버가 남긴 가격
        redis.put("current-price:BTC", "68475000");
        assertRefused(MockbitErrorCode.PRICE_FEED_DELAYED);

        redis.put("current-price-time:BTC", "not-a-number");
        assertRefused(MockbitErrorCode.PRICE_FEED_DELAYED);
    }

    @Test
    void 가격이_아예_없으면_현재가가_없다고_알린다() {
        assertRefused(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE);
    }
}
