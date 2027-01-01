package com.example.mockbit.market.infrastructure;

import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.market.application.MarketDataListener;
import com.example.mockbit.market.domain.MarketTicker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 현재가를 종목 기호를 키로 시세 토픽에 올린다. 이 토픽을 읽는 쪽(KafkaConsumerService)이 현재가를 저장하고
 * 청산·익절·손절·지정가 체결을 처리한다.
 */
@Component
public class PriceTopicForwarder implements MarketDataListener {

    private final KafkaProducerService kafkaProducerService;
    private final String priceTopic;

    public PriceTopicForwarder(
            KafkaProducerService kafkaProducerService,
            @Value("${spring.kafka.topic.btc-price}") String priceTopic
    ) {
        this.kafkaProducerService = kafkaProducerService;
        this.priceTopic = priceTopic;
    }

    @Override
    public void onTicker(MarketTicker ticker) {
        String price = ticker.price().stripTrailingZeros().toPlainString();
        kafkaProducerService.sendMessage(priceTopic, ticker.market().symbol(), price);
    }
}
