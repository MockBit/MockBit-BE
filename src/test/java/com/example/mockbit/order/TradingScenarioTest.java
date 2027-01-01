package com.example.mockbit.order;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.PositionService;
import com.example.mockbit.account.application.PositionTickService;
import com.example.mockbit.account.application.PositionTriggerService;
import com.example.mockbit.account.application.TradingLock;
import com.example.mockbit.account.domain.Account;
import com.example.mockbit.account.domain.Position;
import com.example.mockbit.account.domain.RealizedProfit;
import com.example.mockbit.account.domain.repository.AccountRepository;
import com.example.mockbit.account.domain.repository.PositionRepository;
import com.example.mockbit.account.domain.repository.RealizedProfitRepository;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.infrastructure.kafka.KafkaConsumerService;
import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.common.infrastructure.redis.PriceStore;
import com.example.mockbit.common.infrastructure.redis.RedisService;
import com.example.mockbit.common.infrastructure.websocket.RealTimeProfitWebSocketHandler;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.order.application.LimitOrderMatchingService;
import com.example.mockbit.order.application.OrderResultService;
import com.example.mockbit.order.application.OrderService;
import com.example.mockbit.order.application.PendingLimitOrderBook;
import com.example.mockbit.order.application.PendingSellOrders;
import com.example.mockbit.order.application.TradeNotifier;
import com.example.mockbit.order.application.request.BuyLimitOrderAppRequest;
import com.example.mockbit.order.application.request.BuyMarketOrderAppRequest;
import com.example.mockbit.order.application.request.CancelLimitOrderAppRequest;
import com.example.mockbit.order.application.request.SellLimitOrderAppRequest;
import com.example.mockbit.order.application.request.SellMarketOrderAppRequest;
import com.example.mockbit.order.application.response.BuyLimitOrderAppResponse;
import com.example.mockbit.order.domain.OrderResult;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import com.example.mockbit.order.infrastructure.LegacyLimitOrderMigration;
import com.example.mockbit.order.infrastructure.LimitOrderEventPublisher;
import com.example.mockbit.order.support.InMemoryLimitOrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 주문 접수 → 시세 수신 → 체결 → 정산까지 실제 서비스 객체를 연결해 확인하는 시나리오 테스트.
 * MySQL·Redis·Kafka만 메모리 구현으로 바꿨다. Kafka로 보낸 메시지는 곧바로 소비자에게 전달된다.
 */
class TradingScenarioTest {

    private static final Long USER_ID = 1L;
    private static final String PRICE_TOPIC = "mockbit";
    private static final String CREATE_TOPIC = "limit-orders";
    private static final String CANCEL_TOPIC = "cancel-limit-orders";

    private Account account;
    private Position btc;
    private List<OrderResult> orderResults;
    private List<RealizedProfit> realizedProfits;
    private InMemoryLimitOrderRepository limitOrderRepository;

    private OrderService orderService;
    private OrderResultService orderResultService;
    private PositionService positionService;
    private KafkaConsumerService kafkaConsumerService;

    @BeforeEach
    void setUp() {
        account = new Account(null); // 초기 잔고 1,000만 원
        btc = new Position(null, Market.BTC);
        orderResults = new ArrayList<>();
        realizedProfits = new ArrayList<>();
        limitOrderRepository = new InMemoryLimitOrderRepository();
        ObjectMapper objectMapper = new ObjectMapper();

        AccountRepository accountRepository = mock(AccountRepository.class);
        when(accountRepository.findByUserId(USER_ID)).thenReturn(Optional.of(account));
        when(accountRepository.findByUserIdForUpdate(USER_ID)).thenReturn(Optional.of(account));

        PositionRepository positionRepository = mock(PositionRepository.class);
        when(positionRepository.findByUserIdAndMarket(USER_ID, Market.BTC)).thenReturn(Optional.of(btc));
        when(positionRepository.findUserIdsWithOpenPosition(Market.BTC))
                .thenAnswer(invocation -> btc.hasPosition() ? List.of(USER_ID) : List.of());

        OrderResultRepository orderResultRepository = mock(OrderResultRepository.class);
        when(orderResultRepository.save(any(OrderResult.class))).thenAnswer(invocation -> {
            orderResults.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });

        RealizedProfitRepository realizedProfitRepository = mock(RealizedProfitRepository.class);
        when(realizedProfitRepository.save(any(RealizedProfit.class))).thenAnswer(invocation -> {
            realizedProfits.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });

        Map<String, String> redis = new HashMap<>();
        RedisService redisService = mock(RedisService.class);
        doAnswer(invocation -> redis.put(invocation.getArgument(0), invocation.getArgument(1)))
                .when(redisService).saveData(anyString(), anyString());
        when(redisService.getData(anyString())).thenAnswer(invocation -> redis.get(invocation.<String>getArgument(0)));
        PriceStore priceStore = new PriceStore(redisService, java.time.Clock.systemUTC());

        KafkaProducerService kafkaProducerService = mock(KafkaProducerService.class);
        LimitOrderEventPublisher eventPublisher =
                new LimitOrderEventPublisher(kafkaProducerService, objectMapper, CREATE_TOPIC, CANCEL_TOPIC);
        PendingLimitOrderBook orderBook = new PendingLimitOrderBook();
        RealTimeProfitWebSocketHandler webSocketHandler = new RealTimeProfitWebSocketHandler();
        TradeNotifier tradeNotifier = new TradeNotifier(webSocketHandler);
        // 잠금은 실제 구현을 쓰되, DB에서 다시 읽는 부분만 아무 일도 하지 않게 둔다.
        TradingLock tradingLock = new TradingLock(accountRepository, positionRepository, mock(EntityManager.class));
        PendingSellOrders pendingSellOrders = new PendingSellOrders(limitOrderRepository, orderBook, eventPublisher);

        AccountService accountService = new AccountService(accountRepository, positionRepository, realizedProfitRepository, tradingLock);
        PositionTriggerService positionTriggerService = new PositionTriggerService(
                tradingLock, orderResultRepository, realizedProfitRepository, pendingSellOrders, tradeNotifier);
        PositionTickService positionTickService = new PositionTickService(positionRepository, webSocketHandler, positionTriggerService);
        positionService = new PositionService(positionRepository, tradingLock, pendingSellOrders, priceStore);
        orderResultService = new OrderResultService(
                orderResultRepository, limitOrderRepository, pendingSellOrders, accountService, positionTickService,
                tradingLock, tradeNotifier, priceStore);
        LimitOrderMatchingService matchingService = new LimitOrderMatchingService(
                orderBook, limitOrderRepository, orderResultService, mock(LegacyLimitOrderMigration.class));
        kafkaConsumerService = new KafkaConsumerService(
                priceStore, positionTickService, matchingService, objectMapper, java.time.Clock.systemUTC());

        doAnswer(invocation -> {
            String topic = invocation.getArgument(0);
            String message = invocation.getArgument(2);
            switch (topic) {
                case PRICE_TOPIC -> kafkaConsumerService.handlePrice(null, message);
                case CREATE_TOPIC -> kafkaConsumerService.consumeLimitOrders(message);
                case CANCEL_TOPIC -> kafkaConsumerService.consumeCancelOrder(message);
                default -> throw new IllegalArgumentException(topic);
            }
            return null;
        }).when(kafkaProducerService).sendMessage(anyString(), anyString(), anyString());

        orderService = new OrderService(
                limitOrderRepository, eventPublisher, orderBook, pendingSellOrders,
                accountService, tradingLock, priceStore);

        priceTick("100000000");
    }

    private void priceTick(String price) {
        kafkaConsumerService.handlePrice(null, price);
    }

    @Test
    void 시장가로_롱을_사고_가격이_오른_뒤_시장가로_전량_매도하면_이익이_잔고에_더해진다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");

        priceTick("105000000");
        orderResultService.executeSellMarketOrder(USER_ID, new SellMarketOrderAppRequest(null, "0.1", "LONG", "SELL"));

        // 증거금 100만 + 이익 0.1 BTC × 500만 = 150만
        assertThat(account.getBalance()).isEqualByComparingTo("10500000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(orderResults).hasSize(2);
        assertThat(realizedProfits).hasSize(1);
        assertThat(realizedProfits.get(0).getProfitAmount()).isEqualByComparingTo("500000");
        assertThat(realizedProfits.get(0).getReason()).isEqualTo(RealizedProfit.SELL);

        // 매매기록에는 진입과 매도가 각각 수량·증거금과 함께 남는다
        OrderResult entry = orderResults.get(0);
        assertThat(entry.getOrderType()).isEqualTo(OrderResult.MARKET);
        assertThat(entry.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(entry.getMargin()).isEqualByComparingTo("1000000");
        assertThat(entry.getRealizedProfit()).isNull();
        OrderResult exit = orderResults.get(1);
        assertThat(exit.getOrderType()).isEqualTo(OrderResult.MARKET);
        assertThat(exit.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(exit.getMargin()).isEqualByComparingTo("1000000");
        assertThat(exit.getRealizedProfit()).isEqualByComparingTo("500000");
    }

    @Test
    void 시장가로_숏을_사고_가격이_내린_뒤_매도하면_이익이다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "SHORT", "BUY"));

        priceTick("95000000");
        orderResultService.executeSellMarketOrder(USER_ID, new SellMarketOrderAppRequest(null, "0.1", "SHORT", "SELL"));

        assertThat(account.getBalance()).isEqualByComparingTo("10500000");
    }

    @Test
    void 지정가_매수는_시세가_주문가에_닿을_때_주문가로_체결되고_증거금은_한_번만_빠진다() {
        orderService.executeBuyLimitOrder(USER_ID, new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY"));
        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(orderService.findOrderByUserId(USER_ID).orders()).hasSize(1);

        priceTick("97000000");
        assertThat(btc.hasPosition()).isFalse();

        priceTick("94900000"); // 주문가를 건너뛴 시세

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.10526316"); // 1,000만 / 9,500만
        assertThat(btc.getAvgEntryPrice()).isEqualByComparingTo("95000000");
        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(orderService.findOrderByUserId(USER_ID)).isNull();
        assertThat(orderResults).hasSize(1);
        assertThat(orderResults.get(0).getPrice()).isEqualTo("95000000");
    }

    @Test
    void 체결된_지정가_주문은_같은_시세가_다시_와도_다시_체결되지_않는다() {
        orderService.executeBuyLimitOrder(USER_ID, new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY"));

        priceTick("95000000");
        priceTick("95000000");

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.10526316");
        assertThat(orderResults).hasSize(1);
    }

    @Test
    void 지정가_매수를_취소하면_증거금이_돌아오고_이후_시세가_닿아도_체결되지_않는다() {
        BuyLimitOrderAppResponse order = orderService.executeBuyLimitOrder(
                USER_ID, new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY"));

        orderService.deleteOrderByOrderId(USER_ID, new CancelLimitOrderAppRequest(order.id()));
        priceTick("94000000");

        assertThat(account.getBalance()).isEqualByComparingTo("10000000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(orderResults).isEmpty();
    }

    @Test
    void 지정가_매도로_익절하면_주문가_기준_이익이_잔고에_더해진다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        orderService.executeSellLimitOrder(USER_ID, new SellLimitOrderAppRequest(null, "110000000", "0.1", "LONG", "SELL"));
        assertThat(account.getBalance()).isEqualByComparingTo("9000000"); // 매도 주문 접수로는 원화가 변하지 않는다

        priceTick("105000000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("112000000");

        // 증거금 100만 + 이익 0.1 BTC × 1,000만 = 200만
        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(orderService.findOrderByUserId(USER_ID)).isNull();
    }

    @Test
    void 지정가_매도로_일부만_팔면_남은_포지션은_유지된다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        orderService.executeSellLimitOrder(USER_ID, new SellLimitOrderAppRequest(null, "110000000", "0.04", "LONG", "SELL"));

        priceTick("110000000");

        assertThat(account.getBalance()).isEqualByComparingTo("9800000"); // 증거금 40만 + 이익 40만
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.06");
        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("90400000");
    }

    @Test
    void 롱_포지션은_청산가에_닿으면_청산되고_유지_증거금만_돌아온다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));

        priceTick("91000000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("90400000"); // 청산가 = 1억 × (1 - 1/10 + 0.4%)

        assertThat(btc.hasPosition()).isFalse();
        assertThat(btc.getSide()).isEqualTo("NONE");
        assertThat(account.getBalance()).isEqualByComparingTo("9040000");
        assertThat(realizedProfits).hasSize(1);
        assertThat(realizedProfits.get(0).getProfitAmount()).isEqualByComparingTo("-960000");
        assertThat(realizedProfits.get(0).getReason()).isEqualTo(RealizedProfit.LIQUIDATION);

        OrderResult liquidation = orderResults.get(orderResults.size() - 1);
        assertThat(liquidation.getOrderType()).isEqualTo(OrderResult.LIQUIDATION);
        assertThat(liquidation.getPosition()).isEqualTo("LONG");
        assertThat(liquidation.getRealizedProfit()).isEqualByComparingTo("-960000");
    }

    @Test
    void 숏_포지션은_가격이_청산가를_건너뛰어_오르면_증거금을_모두_잃고_청산된다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "SHORT", "BUY"));

        priceTick("109000000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("111000000"); // 청산가 1억 960만을 건너뜀

        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
    }

    @Test
    void 익절가를_걸어_두면_시세가_닿을_때_전량이_그_시세에_정리된다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", "95000000");

        priceTick("109000000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("110500000");

        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("11050000"); // 증거금 100만 + 이익 105만
        OrderResult exit = orderResults.get(orderResults.size() - 1);
        assertThat(exit.getOrderType()).isEqualTo(OrderResult.TAKE_PROFIT);
        assertThat(exit.getPrice()).isEqualTo("110500000");
        assertThat(realizedProfits.get(0).getReason()).isEqualTo(RealizedProfit.SELL);
    }

    @Test
    void 손절가를_걸어_두면_청산가에_닿기_전에_손실을_끊는다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, null, "95000000");

        priceTick("95000000");

        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("9500000"); // 증거금 100만 - 손실 50만
        assertThat(orderResults.get(orderResults.size() - 1).getOrderType()).isEqualTo(OrderResult.STOP_LOSS);
    }

    @Test
    void 숏의_익절과_손절은_방향이_반대다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "SHORT", "BUY"));
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "90000000", "105000000");

        priceTick("104000000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("90000000");

        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
        assertThat(orderResults.get(orderResults.size() - 1).getOrderType()).isEqualTo(OrderResult.TAKE_PROFIT);
    }

    @Test
    void 익절로_정리된_뒤에는_같은_시세가_다시_와도_아무_일도_없다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", null);

        priceTick("110000000");
        priceTick("110000000");
        priceTick("80000000");

        assertThat(account.getBalance()).isEqualByComparingTo("11000000");
        assertThat(orderResults).hasSize(2);
        assertThat(realizedProfits).hasSize(1);
    }

    @Test
    void 익절가를_해제하면_시세가_닿아도_정리되지_않는다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, "110000000", null);
        positionService.changeTakeProfitAndStopLoss(USER_ID, Market.BTC, null, null);

        priceTick("112000000");

        assertThat(btc.hasPosition()).isTrue();
    }

    @Test
    void 지정가_매도에_묶인_수량은_다른_매도에_쓸_수_없다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        orderService.executeSellLimitOrder(USER_ID, new SellLimitOrderAppRequest(null, "110000000", "0.07", "LONG", "SELL"));
        assertThat(positionService.getPosition(USER_ID, Market.BTC).sellableQuantity()).isEqualTo("0.03000000");

        assertThatThrownBy(() -> orderResultService.executeSellMarketOrder(
                USER_ID, new SellMarketOrderAppRequest(null, "0.05", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);
        assertThatThrownBy(() -> orderService.executeSellLimitOrder(
                USER_ID, new SellLimitOrderAppRequest(null, "120000000", "0.04", "LONG", "SELL")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.QUANTITY_LOCKED_IN_ORDERS);

        orderResultService.executeSellMarketOrder(USER_ID, new SellMarketOrderAppRequest(null, "0.03", "LONG", "SELL"));
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.07");

        // 묶어 둔 수량은 남아 있으므로 지정가 매도가 그대로 체결된다
        priceTick("110000000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(orderService.findOrderByUserId(USER_ID)).isNull();
    }

    @Test
    void 강제_청산되면_남아_있던_지정가_매도_주문도_함께_사라진다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        orderService.executeSellLimitOrder(USER_ID, new SellLimitOrderAppRequest(null, "110000000", "0.1", "LONG", "SELL"));

        priceTick("90000000");

        assertThat(btc.hasPosition()).isFalse();
        assertThat(orderService.findOrderByUserId(USER_ID)).isNull();

        // 다시 같은 방향으로 진입해도 예전 매도 주문이 되살아나 체결되지 않는다
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));
        priceTick("111000000");
        assertThat(btc.hasPosition()).isTrue();
    }

    @Test
    void 레버리지_100배는_0점6퍼센트만_움직여도_청산된다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 100, "LONG", "BUY"));
        assertThat(btc.getLiquidationPrice()).isEqualByComparingTo("99400000");

        priceTick("99500000");
        assertThat(btc.hasPosition()).isTrue();

        priceTick("99400000");
        assertThat(btc.hasPosition()).isFalse();
        assertThat(account.getBalance()).isEqualByComparingTo("9400000"); // 증거금 100만 - 손실 60만
    }

    @Test
    void 롱을_들고_있으면_숏_진입은_시장가도_지정가도_거부된다() {
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "LONG", "BUY"));

        assertThatThrownBy(() -> orderResultService.executeBuyMarketOrder(
                USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "SHORT", "BUY")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);
        assertThatThrownBy(() -> orderService.executeBuyLimitOrder(
                USER_ID, new BuyLimitOrderAppRequest(null, "105000000", "1000000", 10, "SHORT", "BUY")))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.ALREADY_IN_POSITION);

        assertThat(account.getBalance()).isEqualByComparingTo("9000000");
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
    }

    @Test
    void 지정가_매수_대기_중에_반대_포지션이_생기면_체결_대신_증거금을_돌려준다() {
        orderService.executeBuyLimitOrder(USER_ID, new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY"));
        orderResultService.executeBuyMarketOrder(USER_ID, new BuyMarketOrderAppRequest(null, "1000000", 10, "SHORT", "BUY"));
        assertThat(account.getBalance()).isEqualByComparingTo("8000000");

        priceTick("95000000");

        assertThat(account.getBalance()).isEqualByComparingTo("9000000"); // 지정가 증거금 100만 환불
        assertThat(btc.getSide()).isEqualTo("SHORT");
        assertThat(btc.getQuantity()).isEqualByComparingTo("0.1");
        assertThat(orderService.findOrderByUserId(USER_ID)).isNull();
    }

    @Test
    void 업비트_시세가_소수나_지수_표기로_와도_체결한다() {
        orderService.executeBuyLimitOrder(USER_ID, new BuyLimitOrderAppRequest(null, "95000000", "1000000", 10, "LONG", "BUY"));

        priceTick("9.5E7");

        assertThat(btc.getQuantity()).isEqualByComparingTo("0.10526316");
    }
}
