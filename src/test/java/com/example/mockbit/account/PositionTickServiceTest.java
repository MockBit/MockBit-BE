package com.example.mockbit.account;

import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.account.application.PositionTriggerService;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.common.infrastructure.websocket.ProfitUpdate;
import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.market.domain.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PositionTickServiceTest {

    private static final Long USER_ID = 1L;

    @InjectMocks
    private PositionTickService positionTickService;

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private RealTimeProfitWebSocketHandler webSocketHandler;

    @Mock
    private PositionTriggerService positionTriggerService;

    private Position btc;

    @BeforeEach
    void setUp() {
        btc = new Position(null, Market.BTC);
        lenient().when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.of(btc));
    }

    private void openLong() {
        btc.increase("LONG", new BigDecimal("1000000"), new BigDecimal("100000000"), 10); // 0.1 BTC, 청산가 9,040만
    }

    private ProfitUpdate sentUpdate() throws Exception {
        ArgumentCaptor<ProfitUpdate> captor = ArgumentCaptor.forClass(ProfitUpdate.class);
        verify(webSocketHandler).sendProfitUpdate(eq("1"), captor.capture());
        return captor.getValue();
    }

    @Test
    void 시세가_오면_수익과_함께_평단가_청산가_증거금_비율을_보낸다() throws Exception {
        openLong();
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), new BigDecimal("100000000"));

        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("105000000"));

        ProfitUpdate update = sentUpdate();
        assertThat(update.getType()).isEqualTo("PROFIT");
        assertThat(update.getPosition()).isEqualTo("LONG");
        assertThat(update.getProfitAmount()).isEqualByComparingTo("500000");
        assertThat(update.getProfitRate()).isEqualByComparingTo("5");
        assertThat(update.getRoe()).isEqualByComparingTo("50");
        assertThat(update.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(update.getAvgEntryPrice()).isEqualByComparingTo("100000000");
        assertThat(update.getLiquidationPrice()).isEqualByComparingTo("90400000");
        assertThat(update.getMarginRatio()).isEqualByComparingTo("2.67"); // 유지 증거금 4만 / (증거금 100만 + 이익 50만)
        assertThat(update.getTakeProfitPrice()).isEqualByComparingTo("110000000");
        assertThat(update.getStopLossPrice()).isEqualByComparingTo("95000000");
        assertThat(update.getCurrentPrice()).isEqualByComparingTo("105000000");
        verify(positionTriggerService, never()).closeIfTriggered(any(), any(Market.class), any());
    }

    @Test
    void 포지션이_없으면_아무것도_보내지_않는다() throws Exception {
        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("105000000"));

        verify(webSocketHandler, never()).sendProfitUpdate(any(), any());
        verify(positionTriggerService, never()).closeIfTriggered(any(), any(Market.class), any());
    }

    @Test
    void 청산가에_닿으면_포지션을_닫게_하고_닫혔다고_알린다() throws Exception {
        openLong();
        when(positionTriggerService.closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("90400000"))).thenReturn(true);

        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("90400000"));

        ProfitUpdate update = sentUpdate();
        assertThat(update.getType()).isEqualTo("PROFIT");
        assertThat(update.getPosition()).isEqualTo("NONE");
        assertThat(update.getProfitAmount()).isEqualByComparingTo("0");
        assertThat(update.getQuantity()).isEqualByComparingTo("0");
        assertThat(update.getAvgEntryPrice()).isEqualByComparingTo("0");
        assertThat(update.getLiquidationPrice()).isNull();
        assertThat(update.getCurrentPrice()).isNull();
    }

    @Test
    void 익절가나_손절가에_닿아도_포지션을_닫게_한다() {
        openLong();
        btc.changeTakeProfitAndStopLoss(new BigDecimal("110000000"), new BigDecimal("95000000"), new BigDecimal("100000000"));

        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("110000000"));
        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("95000000"));

        verify(positionTriggerService).closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("110000000"));
        verify(positionTriggerService).closeIfTriggered(USER_ID, Market.BTC, new BigDecimal("95000000"));
    }

    @Test
    void 잠금을_잡고_보니_닫을_일이_없어졌으면_아무것도_보내지_않는다() throws Exception {
        openLong();
        when(positionTriggerService.closeIfTriggered(any(), any(Market.class), any())).thenReturn(false);

        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("90000000"));

        verify(webSocketHandler, never()).sendProfitUpdate(any(), any());
    }

    @Test
    void 수익률_전송이_실패해도_예외를_밖으로_던지지_않는다() throws Exception {
        openLong();
        doThrow(new IllegalStateException("연결 끊김")).when(webSocketHandler).sendProfitUpdate(any(), any());

        positionTickService.handleTick(USER_ID, Market.BTC, new BigDecimal("105000000"));

        verify(webSocketHandler).sendProfitUpdate(eq("1"), any());
    }

    @Test
    void 매도로_포지션이_모두_닫혔으면_닫혔다고_알린다() throws Exception {
        positionTickService.notifyIfPositionClosed(USER_ID, Market.BTC);

        assertThat(sentUpdate().getPosition()).isEqualTo("NONE");
    }

    @Test
    void 매도_후에도_포지션이_남아_있으면_따로_알리지_않는다() throws Exception {
        openLong();

        positionTickService.notifyIfPositionClosed(USER_ID, Market.BTC);

        verify(webSocketHandler, never()).sendProfitUpdate(any(), any());
    }
}
