package com.example.mockbit.market;

import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.example.mockbit.market.domain.TradeSide;
import com.example.mockbit.market.infrastructure.PriceTopicForwarder;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PriceTopicForwarderTest {

    private static final String TOPIC = "mockbit";

    private final KafkaProducerService kafka = mock(KafkaProducerService.class);
    private final PriceTopicForwarder forwarder = new PriceTopicForwarder(kafka, TOPIC);

    private static MarketTicker ticker(String price) {
        return new MarketTicker(Market.BTC, new BigDecimal(price), null, null, null, null, null, null, null, null,
                Instant.parse("2027-01-01T13:27:52Z"));
    }

    @Test
    void 현재가는_종목_기호를_키로_시세_토픽에_올린다() {
        forwarder.onTicker(ticker("66831000"));

        verify(kafka).sendMessage(TOPIC, "BTC", "66831000");
    }

    @Test
    void 가격은_지수_표기나_뒤에_붙은_0_없이_올린다() {
        forwarder.onTicker(ticker("1.45123E+8"));
        forwarder.onTicker(ticker("66842000.00"));
        forwarder.onTicker(ticker("0.50"));

        verify(kafka).sendMessage(TOPIC, "BTC", "145123000");
        verify(kafka).sendMessage(TOPIC, "BTC", "66842000");
        verify(kafka).sendMessage(TOPIC, "BTC", "0.5");
    }

    @Test
    void 체결과_호가는_토픽에_올리지_않는다() {
        forwarder.onTrade(new MarketTrade(Market.BTC, BigDecimal.ONE, BigDecimal.ONE, TradeSide.BUY, Instant.now()));
        forwarder.onOrderBook(new OrderBookSnapshot(Market.BTC, List.of(), List.of(), null, null, Instant.now()));

        verifyNoInteractions(kafka);
    }
}
