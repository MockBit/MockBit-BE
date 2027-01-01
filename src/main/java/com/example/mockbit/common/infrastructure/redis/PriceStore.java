package com.example.mockbit.common.infrastructure.redis;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * 종목별 현재 가격과 그 가격을 받은 시각을 Redis에 저장하고 읽는다.
 * 시세가 끊겨 가격이 오래되면 현재가로 쓰지 않는다. 멈춘 가격으로 주문이 체결되면 안 되기 때문이다.
 */
@Component
@RequiredArgsConstructor
public class PriceStore {

    /**
     * 이보다 오래된 가격은 현재가로 쓰지 않는다.
     * 시세 연결이 정상이면 거래가 없는 동안에도 10초마다 현재가를 다시 받아 오므로(UpbitMarketFeed), 이 안에 늘 새 값이 있다.
     */
    public static final Duration MAX_AGE = Duration.ofSeconds(20);

    private static final String KEY_PREFIX = "current-price:";
    private static final String TIME_KEY_PREFIX = "current-price-time:";

    private final RedisService redisService;
    private final Clock clock;

    /**
     * @param receivedAt 거래소에서 이 가격을 받은 시각
     */
    public void save(Market market, BigDecimal price, Instant receivedAt) {
        redisService.saveData(keyOf(market), price.toPlainString());
        redisService.saveData(timeKeyOf(market), String.valueOf(receivedAt.toEpochMilli()));
    }

    /**
     * 주문 체결과 검증에 쓰는 현재가.
     *
     * @throws MockBitException 가격이 없으면 NOT_EXISTS_CURRENT_PRICE, 있어도 MAX_AGE보다 오래됐으면 PRICE_FEED_DELAYED
     */
    public BigDecimal getCurrentPrice(Market market) {
        String price = redisService.getData(keyOf(market));
        if (price == null) {
            throw new MockBitException(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE);
        }
        if (isOutdated(redisService.getData(timeKeyOf(market)))) {
            throw new MockBitException(MockbitErrorCode.PRICE_FEED_DELAYED);
        }
        try {
            return new BigDecimal(price);
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE, e);
        }
    }

    /** 받은 시각이 없거나 읽을 수 없는 가격도 오래된 것으로 본다. */
    private boolean isOutdated(String receivedAtMillis) {
        if (receivedAtMillis == null) {
            return true;
        }
        try {
            Instant receivedAt = Instant.ofEpochMilli(Long.parseLong(receivedAtMillis.trim()));
            return Duration.between(receivedAt, clock.instant()).compareTo(MAX_AGE) > 0;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private String keyOf(Market market) {
        return KEY_PREFIX + market.symbol();
    }

    private String timeKeyOf(Market market) {
        return TIME_KEY_PREFIX + market.symbol();
    }
}
