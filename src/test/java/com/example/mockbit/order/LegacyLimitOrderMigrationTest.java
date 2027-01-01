package com.example.mockbit.order;

import com.example.mockbit.order.domain.LimitOrderRecord;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRecordRepository;
import com.example.mockbit.order.infrastructure.LegacyLimitOrderMigration;
import com.example.mockbit.order.infrastructure.RedisLimitOrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LegacyLimitOrderMigrationTest {

    @InjectMocks
    private LegacyLimitOrderMigration migration;

    @Mock
    private RedisLimitOrderRepository redisRepository;

    @Mock
    private LimitOrderRecordRepository recordRepository;

    private Order redisOrder(String id) {
        return Order.builder()
                .id(id).userId(1L).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").orderedAt("2026-12-30T00:30:00Z")
                .build();
    }

    @Test
    void Redis에_남은_주문을_DB로_옮기고_Redis에서는_지운다() {
        Order order = redisOrder("7");
        when(redisRepository.findAll()).thenReturn(List.of(order));
        when(recordRepository.existsByLegacyKey("redis:7:2026-12-30T00:30:00Z")).thenReturn(false);

        int moved = migration.migrate();

        assertThat(moved).isEqualTo(1);
        ArgumentCaptor<LimitOrderRecord> saved = ArgumentCaptor.forClass(LimitOrderRecord.class);
        verify(recordRepository).save(saved.capture());
        assertThat(saved.getValue().getLegacyKey()).isEqualTo("redis:7:2026-12-30T00:30:00Z");
        assertThat(saved.getValue().getUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getLimitPrice()).isEqualByComparingTo("95000000");
        verify(redisRepository).delete(order);
    }

    @Test
    void 이미_옮긴_주문은_다시_넣지_않고_Redis에서만_지운다() {
        Order order = redisOrder("7");
        when(redisRepository.findAll()).thenReturn(List.of(order));
        when(recordRepository.existsByLegacyKey("redis:7:2026-12-30T00:30:00Z")).thenReturn(true);

        int moved = migration.migrate();

        assertThat(moved).isZero();
        verify(recordRepository, never()).save(any());
        verify(redisRepository).delete(order);
    }

    @Test
    void 한_주문을_옮기다_실패하면_그_주문은_Redis에_남기고_나머지는_옮긴다() {
        Order broken = redisOrder("7");
        Order fine = redisOrder("8");
        when(redisRepository.findAll()).thenReturn(List.of(broken, fine));
        when(recordRepository.existsByLegacyKey("redis:7:2026-12-30T00:30:00Z"))
                .thenThrow(new IllegalStateException("DB 연결 끊김"));
        when(recordRepository.existsByLegacyKey("redis:8:2026-12-30T00:30:00Z")).thenReturn(false);

        int moved = migration.migrate();

        assertThat(moved).isEqualTo(1);
        verify(redisRepository, never()).delete(broken);
        verify(redisRepository).delete(fine);
    }

    @Test
    void 옮길_주문이_없으면_아무것도_하지_않는다() {
        when(redisRepository.findAll()).thenReturn(List.of());

        assertThat(migration.migrate()).isZero();
        verify(recordRepository, never()).save(any());
    }
}
