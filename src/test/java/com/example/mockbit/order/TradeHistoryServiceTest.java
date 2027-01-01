package com.example.mockbit.order;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.TradeHistoryService;
import com.example.mockbit.order.application.response.TradeHistoryAppResponse;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TradeHistoryServiceTest {

    private static final Long USER_ID = 1L;

    @Mock
    private OrderResultRepository orderResultRepository;

    @InjectMocks
    private TradeHistoryService tradeHistoryService;

    private OrderResult entry() {
        OrderResult entry = new OrderResult(
                USER_ID, Market.BTC, "100000000", "2026-12-30T00:00:00Z", "100000000", "1000000", 10, "LONG", "BUY");
        entry.recordOpen(OrderResult.MARKET, new BigDecimal("0.1"), new BigDecimal("1000000"));
        return entry;
    }

    @Test
    void 내_체결_기록을_요청한_페이지만큼_돌려준다() {
        PageRequest pageRequest = PageRequest.of(1, 2);
        Page<OrderResult> page = new PageImpl<>(List.of(entry(), entry()), pageRequest, 5);
        when(orderResultRepository.findByUserIdOrderByIdDesc(USER_ID, pageRequest)).thenReturn(page);

        TradeHistoryAppResponse response = tradeHistoryService.getHistory(USER_ID, 1, 2);

        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
        assertThat(response.hasNext()).isTrue();
        assertThat(response.trades()).hasSize(2);
        assertThat(response.trades().get(0).orderType()).isEqualTo("MARKET");
    }

    @Test
    void 기록이_없으면_빈_목록을_돌려준다() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(orderResultRepository.findByUserIdOrderByIdDesc(USER_ID, pageRequest)).thenReturn(Page.empty(pageRequest));

        TradeHistoryAppResponse response = tradeHistoryService.getHistory(USER_ID, 0, 20);

        assertThat(response.trades()).isEmpty();
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    void 한_페이지_크기는_최대_100건으로_제한한다() {
        PageRequest capped = PageRequest.of(0, 100);
        when(orderResultRepository.findByUserIdOrderByIdDesc(USER_ID, capped)).thenReturn(Page.empty(capped));

        TradeHistoryAppResponse response = tradeHistoryService.getHistory(USER_ID, 0, 5000);

        verify(orderResultRepository).findByUserIdOrderByIdDesc(USER_ID, capped);
        assertThat(response.size()).isEqualTo(100);
    }

    @Test
    void 음수_페이지나_0_이하_크기는_거부한다() {
        assertThatThrownBy(() -> tradeHistoryService.getHistory(USER_ID, -1, 20))
                .isInstanceOf(MockBitException.class)
                .hasMessage(MockbitErrorCode.INVALID_PAGE_REQUEST.getMessage());
        assertThatThrownBy(() -> tradeHistoryService.getHistory(USER_ID, 0, 0))
                .isInstanceOf(MockBitException.class)
                .hasMessage(MockbitErrorCode.INVALID_PAGE_REQUEST.getMessage());

        verifyNoInteractions(orderResultRepository);
    }
}
