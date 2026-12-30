package com.example.mockbit.order.infrastructure;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.order.domain.Order;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 지정가 주문 등록·취소를 Kafka로 알린다.
 */
@Component
public class LimitOrderEventPublisher {

    private final KafkaProducerService kafkaProducerService;
    private final ObjectMapper objectMapper;
    private final String createTopic;
    private final String cancelTopic;

    public LimitOrderEventPublisher(
            KafkaProducerService kafkaProducerService,
            ObjectMapper objectMapper,
            @Value("${spring.kafka.topic.create-limit-order}") String createTopic,
            @Value("${spring.kafka.topic.cancel-limit-order}") String cancelTopic
    ) {
        this.kafkaProducerService = kafkaProducerService;
        this.objectMapper = objectMapper;
        this.createTopic = createTopic;
        this.cancelTopic = cancelTopic;
    }

    public void publishCreated(Order order) {
        kafkaProducerService.sendMessage(createTopic, order.getPrice(), serialize(order));
    }

    public void publishCancelled(Order order) {
        kafkaProducerService.sendMessage(cancelTopic, order.getPrice(), serialize(order));
    }

    private String serialize(Order order) {
        try {
            return objectMapper.writeValueAsString(order);
        } catch (JsonProcessingException e) {
            throw new MockBitException(MockbitErrorCode.ORDER_ERROR, e);
        }
    }
}
