package com.example.mockbit.account;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.ClosedPosition;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    private static final Long USER_ID = 1L;
    private static final BigDecimal PRICE = new BigDecimal("100000000");

    @InjectMocks
    private AccountService accountService;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private PositionRepository positionRepository;

    @Mock
    private RealizedProfitRepository realizedProfitRepository;

    @Mock
    private TradingLock tradingLock;

    private Account account;
    private Position btc;

    @BeforeEach
    void setUp() {
        account = new Account(null); // 초기 잔고 1,000만 원
        btc = new Position(null, Market.BTC);
        lenient().when(accountRepository.findByUserId(USER_ID)).thenReturn(Optional.of(account));
        lenient().when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.of(btc));
        lenient().when(tradingLock.acquire(USER_ID, Market.BTC)).thenReturn(new TradingLock.LockedAccount(account, btc));
        lenient().when(tradingLock.lockAccount(USER_ID)).thenReturn(account);
    }

    @Test
    void 잔고와_포지션을_바꾸는_작업은_사용자_잠금을_잡고_한다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");
        accountService.closePosition(USER_ID, Market.BTC, new BigDecimal("0.1"), PRICE, null);
        accountService.reserveMargin(USER_ID, new BigDecimal("1000000"));
        accountService.openReservedPosition(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");
        accountService.releaseMargin(USER_ID, new BigDecimal("1000000"));

        // 포지션을 바꾸는 세 작업은 계좌와 포지션을, 증거금만 바꾸는 두 작업은 계좌만 잠근다.
        verify(tradingLock, times(3)).acquire(USER_ID, Market.BTC);
        verify(tradingLock, times(2)).lockAccount(USER_ID);
    }

    @Test
    void 시장가_매수는_증거금을_차감하고_포지션에_진입한다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");

        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 잔고보다_큰_금액은_매수할_수_없다() {
        assertThatThrownBy(() -> accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("20000000"), PRICE, 10, "LONG"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_BALANCE);

        assertThat(account.getBalance()).isEqualByComparingTo("10000000");
        assertThat(btc.hasPosition()).isFalse();
    }

    @Test
    void 반대_포지션을_들고_있으면_매수할_수_없고_잔고도_그대로다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");

        assertThatThrownBy(() -> accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "SHORT"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);

        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
    }

    @Test
    void 지정가_매수는_접수_때_한_번만_증거금을_차감한다() {
        BigDecimal margin = new BigDecimal("1000000");

        accountService.reserveMargin(USER_ID, margin);
        accountService.openReservedPosition(USER_ID, Market.BTC, margin, PRICE, 10, "LONG");

        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 증거금_환불은_잔고를_되돌린다() {
        BigDecimal margin = new BigDecimal("1000000");
        accountService.reserveMargin(USER_ID, margin);

        accountService.releaseMargin(USER_ID, margin);

        assertThat(account.getBalance()).isEqualByComparingTo("10000000");
    }

    @Test
    void 매도하면_증거금과_실현_손익이_잔고로_돌아온다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");

        ClosedPosition closed = accountService.closePosition(
                USER_ID, Market.BTC, new BigDecimal("0.1"), new BigDecimal("110000000"), null);

        assertThat(closed.settlement()).isEqualByComparingTo("2000000");
        assertThat(closed.quantity()).isEqualByComparingTo("0.1");
        assertThat(closed.margin()).isEqualByComparingTo("1000000");
        assertThat(closed.realizedProfit()).isEqualByComparingTo("1000000");
        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
        assertThat(btc.hasPosition()).isFalse();
    }

    @Test
    void 매도하면_실현_손익을_기록한다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");

        accountService.closePosition(USER_ID, Market.BTC, new BigDecimal("0.04"), new BigDecimal("95000000"), null);

        ArgumentCaptor<RealizedProfit> captor = ArgumentCaptor.forClass(RealizedProfit.class);
        verify(realizedProfitRepository).save(captor.capture());
        RealizedProfit recorded = captor.getValue();
        assertThat(recorded.getUserId()).isEqualTo(USER_ID);
        assertThat(recorded.getProfitAmount()).isEqualByComparingTo("-200000"); // 0.04 BTC × -500만
        assertThat(recorded.getMargin()).isEqualByComparingTo("400000");
        assertThat(recorded.getPosition()).isEqualTo("LONG");
        assertThat(recorded.getReason()).isEqualTo(RealizedProfit.SELL);
        assertThat(recorded.getClosedAt()).isNotNull();
    }

    @Test
    void 체결이_거부된_매도는_실현_손익을_남기지_않는다() {
        assertThatThrownBy(() -> accountService.closePosition(USER_ID, Market.BTC, new BigDecimal("0.1"), PRICE, null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.NOT_ENOUGH_QUANTITY);

        verifyNoInteractions(realizedProfitRepository);
    }

    @Test
    void 주문_당시와_포지션이_달라졌으면_매도_체결을_거부한다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "SHORT");

        assertThatThrownBy(() -> accountService.closePosition(USER_ID, Market.BTC, new BigDecimal("0.1"), PRICE, "LONG"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 반대_포지션_보유_여부를_미리_확인할_수_있다() {
        accountService.buyAtMarket(USER_ID, Market.BTC, new BigDecimal("1000000"), PRICE, 10, "LONG");

        accountService.validatePositionOpenable(USER_ID, Market.BTC, "LONG");
        assertThatThrownBy(() -> accountService.validatePositionOpenable(USER_ID, Market.BTC, "SHORT"))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);
    }
}
