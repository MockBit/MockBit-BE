package com.example.mockbit.order;

import com.example.mockbit.order.domain.LimitOrderRecord;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.domain.repository.LimitOrderRecordRepository;
import com.example.mockbit.order.infrastructure.JpaLimitOrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JpaLimitOrderRepositoryTest {

    @InjectMocks
    private JpaLimitOrderRepository repository;

    @Mock
    private LimitOrderRecordRepository recordRepository;

    private Order order() {
        return Order.builder()
                .userId(1L).price("95000000").marketPrice("100000000").orderPrice("1000000")
                .leverage(10).position("LONG").sellOrBuy("BUY").orderedAt("2026-12-31T00:30:00Z")
                .build();
    }

    private LimitOrderRecord record(long id) {
        LimitOrderRecord record = LimitOrderRecord.from(order());
        ReflectionTestUtils.setField(record, "id", id);
        return record;
    }

    @Test
    void 저장하면_DB가_발급한_번호가_주문_ID가_된다() {
        when(recordRepository.save(any(LimitOrderRecord.class))).thenAnswer(invocation -> {
            LimitOrderRecord saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 15L);
            return saved;
        });
        Order order = order();

        repository.save(order);

        assertThat(order.getId()).isEqualTo("15");
    }

    @Test
    void 주문_ID로_조회한다() {
        when(recordRepository.findById(15L)).thenReturn(Optional.of(record(15L)));

        assertThat(repository.findById("15")).get().extracting(Order::getId).isEqualTo("15");
        assertThat(repository.findById("16")).isEmpty();
    }

    @Test
    void 숫자가_아닌_주문_ID는_없는_주문으로_본다() {
        assertThat(repository.findById("abc")).isEmpty();
        assertThat(repository.findById(null)).isEmpty();

        verify(recordRepository, never()).findById(anyLong());
    }

    @Test
    void 사용자별_전체_목록을_접수_순서로_돌려준다() {
        when(recordRepository.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of(record(3L), record(5L)));
        when(recordRepository.findAllByOrderByIdAsc()).thenReturn(List.of(record(3L), record(4L), record(5L)));

        assertThat(repository.findByUserId(1L)).extracting(Order::getId).containsExactly("3", "5");
        assertThat(repository.findAll()).extracting(Order::getId).containsExactly("3", "4", "5");
    }

    @Test
    void 삭제는_실제로_지운_쪽만_참을_받는다() {
        Order order = order();
        order.setId("15");
        when(recordRepository.deleteByOrderId(15L)).thenReturn(1, 0);

        assertThat(repository.delete(order)).isTrue();
        assertThat(repository.delete(order)).isFalse();
    }

    @Test
    void ID가_없는_주문은_지울_것이_없다() {
        assertThat(repository.delete(order())).isFalse();

        verify(recordRepository, never()).deleteByOrderId(anyLong());
    }
}
