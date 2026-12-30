package com.example.mockbit.common.infrastructure.redis;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 현재 BTC 가격을 Redis에 저장하고 읽는다.
 */
@Component
public class BtcPriceStore {

    private final RedisService redisService;
    private final String currentPriceKey;

    public BtcPriceStore(
            RedisService redisService,
            @Value("${spring.data.redis.current-price-key}") String currentPriceKey
    ) {
        this.redisService = redisService;
        this.currentPriceKey = currentPriceKey;
    }

    public void save(BigDecimal price) {
        redisService.saveData(currentPriceKey, price.toPlainString());
    }

    public BigDecimal getCurrentPrice() {
        String price = redisService.getData(currentPriceKey);
        if (price == null) {
            throw new MockBitException(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE);
        }
        try {
            return new BigDecimal(price);
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE, e);
        }
    }
}
