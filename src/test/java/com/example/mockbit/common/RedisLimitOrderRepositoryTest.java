package com.example.mockbit.common;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.common.infrastructure.redis.RedisService;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.infrastructure.RedisLimitOrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

/**
 * Redis에 문자열만 저장된다는 조건에서 주문 저장소와 현재가 저장소가 같은 키로 쓰고 읽는지 확인한다.
 */
@ExtendWith(MockitoExtension.class)
class RedisLimitOrderRepositoryTest {

    @Mock
    private RedisService redisService;

    private final Map<String, String> values = new HashMap<>();
    private final Map<String, List<String>> lists = new HashMap<>();

    private RedisLimitOrderRepository repository;

    @BeforeEach
    void setUp() {
        lenient().doAnswer(invocation -> values.put(invocation.getArgument(0), invocation.getArgument(1)))
                .when(redisService).saveData(anyString(), anyString());
        lenient().when(redisService.getData(anyString()))
                .thenAnswer(invocation -> values.get(invocation.<String>getArgument(0)));
        lenient().when(redisService.deleteData(anyString()))
                .thenAnswer(invocation -> values.remove(invocation.<String>getArgument(0)) != null);
        lenient().when(redisService.getKeys(anyString())).thenAnswer(invocation -> {
            String prefix = invocation.<String>getArgument(0).replace("*", "");
            return values.keySet().stream().filter(key -> key.startsWith(prefix)).collect(Collectors.toSet());
        });
        lenient().doAnswer(invocation -> {
            lists.computeIfAbsent(invocation.getArgument(0), key -> new ArrayList<>()).add(0, invocation.getArgument(1));
            return null;
        }).when(redisService).saveListData(anyString(), anyString());
        lenient().when(redisService.getListData(anyString()))
                .thenAnswer(invocation -> List.copyOf(lists.getOrDefault(invocation.<String>getArgument(0), List.of())));
        lenient().doAnswer(invocation -> lists.getOrDefault(invocation.<String>getArgument(0), new ArrayList<>())
                        .remove(invocation.<String>getArgument(1)))
                .when(redisService).removeListData(anyString(), anyString());

        repository = new RedisLimitOrderRepository(redisService, new ObjectMapper());
    }

    private Order order(String id, Long userId) {
        return Order.builder()
                .id(id).userId(userId).price("95000000").marketPrice("100000000")
                .orderPrice("1000000").leverage(10).position("LONG").sellOrBuy("BUY")
                .build();
    }

    @Test
    void 저장한_주문을_주문_ID와_사용자_ID로_찾을_수_있다() {
        repository.save(order("7", 1L));
        repository.save(order("8", 1L));
        repository.save(order("9", 2L));

        assertThat(repository.findById("7")).contains(order("7", 1L));
        assertThat(repository.findByUserId(1L)).extracting(Order::getId).containsExactlyInAnyOrder("7", "8");
        assertThat(repository.findAll()).hasSize(3);
    }

    @Test
    void 기존과_같은_Redis_키를_쓴다() {
        repository.save(order("7", 1L));

        assertThat(values).containsKey("Order_Details:7");
        assertThat(lists).containsKey("Orders:1");
    }

    @Test
    void 삭제하면_상세와_사용자_목록에서_모두_지워진다() {
        Order order = order("7", 1L);
        repository.save(order);

        assertThat(repository.delete(order)).isTrue();

        assertThat(values).isEmpty();
        assertThat(lists.get("Orders:1")).isEmpty();
        assertThat(repository.findByUserId(1L)).isEmpty();
    }

    @Test
    void 이미_지워진_주문을_다시_지우면_false를_돌려준다() {
        Order order = order("7", 1L);
        repository.save(order);
        repository.delete(order);

        assertThat(repository.delete(order)).isFalse();
    }

    @Test
    void 현재가는_문자열로_저장하고_숫자로_읽는다() {
        PriceStore priceStore = new PriceStore(redisService, java.time.Clock.systemUTC());

        priceStore.save(Market.BTC, new BigDecimal("1.45123E+8"), java.time.Instant.now());

        assertThat(values.get("current-price:BTC")).isEqualTo("145123000");
        assertThat(priceStore.getCurrentPrice(Market.BTC)).isEqualByComparingTo("145123000");
    }

    @Test
    void 현재가가_없으면_예외를_던진다() {
        PriceStore priceStore = new PriceStore(redisService, java.time.Clock.systemUTC());

        assertThatThrownBy(() -> priceStore.getCurrentPrice(Market.BTC))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_EXISTS_CURRENT_PRICE);
    }
}
