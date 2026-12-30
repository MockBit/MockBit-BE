package com.example.mockbit.order.infrastructure;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.RedisService;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 예전 미체결 주문 저장소. 지금은 DB 저장소(JpaLimitOrderRepository)를 쓰고,
 * 이 클래스는 Redis에 남아 있는 주문을 DB로 옮길 때만 쓴다.
 */
@Repository
@RequiredArgsConstructor
public class RedisLimitOrderRepository implements LimitOrderRepository {

    private static final String ORDER_ID_SEQUENCE_KEY = "orderId";
    private static final String USER_ORDERS_KEY = "Orders:%s"; // %s = userId; value = List OrderId
    private static final String ORDER_DETAIL_KEY = "Order_Details:%s"; // %s = orderId; value = Order JSON
    private static final String ORDER_DETAIL_KEY_PATTERN = "Order_Details:*";

    private final RedisService redisService;
    private final ObjectMapper objectMapper;

    @Override
    public void save(Order order) {
        if (order.getId() == null) {
            order.setId(String.valueOf(redisService.setGeneratedValue(ORDER_ID_SEQUENCE_KEY)));
        }
        redisService.saveData(detailKey(order.getId()), serialize(order));
        redisService.saveListData(userOrdersKey(order.getUserId()), order.getId());
    }

    @Override
    public Optional<Order> findById(String orderId) {
        return findByKey(detailKey(orderId));
    }

    @Override
    public List<Order> findByUserId(Long userId) {
        return redisService.getListData(userOrdersKey(userId)).stream()
                .map(this::findById)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public List<Order> findAll() {
        return redisService.getKeys(ORDER_DETAIL_KEY_PATTERN).stream()
                .map(this::findByKey)
                .flatMap(Optional::stream)
                .toList();
    }

    @Override
    public boolean delete(Order order) {
        boolean deleted = redisService.deleteData(detailKey(order.getId()));
        redisService.removeListData(userOrdersKey(order.getUserId()), order.getId());
        return deleted;
    }

    private Optional<Order> findByKey(String key) {
        String orderJson = redisService.getData(key);
        if (orderJson == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(orderJson, Order.class));
        } catch (JsonProcessingException e) {
            throw new MockBitException(MockbitErrorCode.REDIS_DESERIALIZE_ERROR, e);
        }
    }

    private String serialize(Order order) {
        try {
            return objectMapper.writeValueAsString(order);
        } catch (JsonProcessingException e) {
            throw new MockBitException(MockbitErrorCode.REDIS_SERIALIZE_ERROR, e);
        }
    }

    private String userOrdersKey(Long userId) {
        return String.format(USER_ORDERS_KEY, userId);
    }

    private String detailKey(String orderId) {
        return String.format(ORDER_DETAIL_KEY, orderId);
    }
}
