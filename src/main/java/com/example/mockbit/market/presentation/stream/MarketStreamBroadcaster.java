package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.market.application.MarketDataListener;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 거래소에서 받은 현재가·체결·호가를 구독한 화면들에 나눠 보낸다. 거래소 연결 하나로 모든 화면을 감당한다.
 * <p>
 * 보내는 일은 모두 이 클래스의 스레드(market-stream)가 FLUSH_INTERVAL마다 한다. 시세를 받는 스레드는 값을 맡겨 두기만 한다.
 * 화면 하나가 느려도 현재가 수신이 밀리지 않게 하기 위해서다(현재가가 밀리면 청산과 체결이 함께 밀린다).
 * <ul>
 *   <li>현재가와 호가는 가장 새것만 뜻이 있으므로 마지막 값 하나만 보낸다. 그 사이에 여러 번 바뀌었어도 한 번이다.</li>
 *   <li>체결은 한 건이라도 빠지면 차트의 거래량이 틀어지므로 받은 순서대로 모두 보낸다.</li>
 *   <li>새로 구독한 화면에는 기억해 둔 현재가·호가를 바로 한 번 보낸다. 다음 변화를 기다리며 빈 화면을 보지 않게 한다.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MarketStreamBroadcaster implements MarketDataListener {

    static final Duration FLUSH_INTERVAL = Duration.ofMillis(200);
    /** 이보다 오래된 현재가·호가는 새로 구독한 화면에 보내지 않는다. 시세가 끊긴 동안의 옛 값을 지금 값처럼 보이지 않게 한다. */
    static final Duration SNAPSHOT_MAX_AGE = Duration.ofSeconds(30);
    /** 보내기를 기다리는 체결의 한도. 넘치면 새로 온 체결을 버린다(보내는 쪽이 오래 막혔을 때만 닿는다). */
    static final int MAX_PENDING_TRADES = 5_000;

    private final Clock clock;

    /** 구독 단위 → (세션 ID → 세션). 세션은 동시 전송을 막는 래퍼로 감싼 것을 받는다. */
    private final Map<StreamTopic, Map<String, WebSocketSession>> subscribers = new ConcurrentHashMap<>();
    private final Map<Market, Received<MarketTicker>> tickers = new ConcurrentHashMap<>();
    private final Map<Market, Received<OrderBookSnapshot>> orderBooks = new ConcurrentHashMap<>();
    /** 마지막으로 보낸 뒤 값이 바뀐 현재가·호가 */
    private final Set<StreamTopic> changed = ConcurrentHashMap.newKeySet();
    private final ArrayBlockingQueue<MarketTrade> pendingTrades = new ArrayBlockingQueue<>(MAX_PENDING_TRADES);
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "market-stream");
        thread.setDaemon(true);
        return thread;
    });

    private volatile boolean tradeOverflowLogged;

    @PostConstruct
    void start() {
        scheduler.scheduleWithFixedDelay(this::flush, FLUSH_INTERVAL.toMillis(), FLUSH_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }

    @Override
    public void onTicker(MarketTicker ticker) {
        tickers.put(ticker.market(), new Received<>(ticker, clock.instant()));
        changed.add(new StreamTopic(ticker.market(), StreamChannel.TICKER));
    }

    @Override
    public void onOrderBook(OrderBookSnapshot orderBook) {
        orderBooks.put(orderBook.market(), new Received<>(orderBook, clock.instant()));
        changed.add(new StreamTopic(orderBook.market(), StreamChannel.ORDER_BOOK));
    }

    @Override
    public void onTrade(MarketTrade trade) {
        if (!hasSubscribers(new StreamTopic(trade.market(), StreamChannel.TRADE))) {
            return;
        }
        if (pendingTrades.offer(trade)) {
            tradeOverflowLogged = false;
        } else if (!tradeOverflowLogged) {
            tradeOverflowLogged = true;
            log.warn("보내기를 기다리는 체결이 {}건을 넘어 새 체결을 버립니다.", MAX_PENDING_TRADES);
        }
    }

    /**
     * 맡아 둔 체결과 바뀐 현재가·호가를 구독한 화면들에 보낸다. 어떤 오류가 나도 밖으로 던지지 않는다(던지면 다음 전송이 멈춘다).
     */
    void flush() {
        try {
            MarketTrade trade;
            while ((trade = pendingTrades.poll()) != null) {
                StreamTopic topic = new StreamTopic(trade.market(), StreamChannel.TRADE);
                if (hasSubscribers(topic)) {
                    send(topic, MarketStreamMessages.trade(trade));
                }
            }
            for (StreamTopic topic : Set.copyOf(changed)) {
                changed.remove(topic);
                if (!hasSubscribers(topic)) {
                    continue;
                }
                String message = latestMessage(topic, Instant.MIN);
                if (message != null) {
                    send(topic, message);
                }
            }
        } catch (Throwable e) {
            log.error("시세를 화면에 보내는 중 오류가 났습니다. - Error: {}", e.getMessage(), e);
        }
    }

    /**
     * 세션이 한 종목의 시세들을 구독한다. 구독 확인을 보내고, 기억해 둔 현재가·호가가 있으면 바로 보낸다.
     */
    public void subscribe(WebSocketSession session, Market market, Collection<StreamChannel> channels) {
        for (StreamChannel channel : channels) {
            subscribers.computeIfAbsent(new StreamTopic(market, channel), key -> new ConcurrentHashMap<>())
                    .put(session.getId(), session);
        }
        sendTo(session, MarketStreamMessages.subscribed(market, channels));

        Instant freshSince = clock.instant().minus(SNAPSHOT_MAX_AGE);
        for (StreamChannel channel : channels) {
            String latest = latestMessage(new StreamTopic(market, channel), freshSince);
            if (latest != null) {
                sendTo(session, latest);
            }
        }
    }

    public void unsubscribe(WebSocketSession session, Market market, Collection<StreamChannel> channels) {
        for (StreamChannel channel : channels) {
            removeFrom(new StreamTopic(market, channel), session.getId());
        }
        sendTo(session, MarketStreamMessages.unsubscribed(market, channels));
    }

    /** 닫힌 세션의 구독을 모두 지운다. */
    public void remove(WebSocketSession session) {
        for (StreamTopic topic : Set.copyOf(subscribers.keySet())) {
            removeFrom(topic, session.getId());
        }
    }

    /** 세션에 메시지 하나를 보낸다. 보내지 못한 세션은 닫는다. */
    public void sendTo(WebSocketSession session, String message) {
        if (!session.isOpen()) {
            remove(session);
            return;
        }
        try {
            session.sendMessage(new TextMessage(message));
        } catch (Exception e) {
            log.debug("시세를 보내지 못한 연결을 닫습니다. - Session: {}, Error: {}", session.getId(), e.getMessage());
            remove(session);
            closeQuietly(session);
        }
    }

    private void send(StreamTopic topic, String message) {
        Map<String, WebSocketSession> sessions = subscribers.get(topic);
        if (sessions == null) {
            return;
        }
        for (WebSocketSession session : sessions.values()) {
            sendTo(session, message);
        }
    }

    /** 기억해 둔 현재가·호가 메시지. 없거나 freshSince보다 먼저 받은 값이면 null이다. 체결은 기억해 두지 않는다. */
    private String latestMessage(StreamTopic topic, Instant freshSince) {
        if (topic.channel() == StreamChannel.TICKER) {
            Received<MarketTicker> ticker = tickers.get(topic.market());
            return ticker == null || ticker.at().isBefore(freshSince) ? null : MarketStreamMessages.ticker(ticker.value());
        }
        if (topic.channel() == StreamChannel.ORDER_BOOK) {
            Received<OrderBookSnapshot> orderBook = orderBooks.get(topic.market());
            return orderBook == null || orderBook.at().isBefore(freshSince) ? null : MarketStreamMessages.orderBook(orderBook.value());
        }
        return null;
    }

    private boolean hasSubscribers(StreamTopic topic) {
        Map<String, WebSocketSession> sessions = subscribers.get(topic);
        return sessions != null && !sessions.isEmpty();
    }

    private void removeFrom(StreamTopic topic, String sessionId) {
        subscribers.computeIfPresent(topic, (key, sessions) -> {
            sessions.remove(sessionId);
            return sessions.isEmpty() ? null : sessions;
        });
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close(CloseStatus.SESSION_NOT_RELIABLE);
        } catch (Exception ignored) {
            // 이미 닫힌 연결
        }
    }

    /**
     * @param at 서버가 이 값을 받은 시각
     */
    private record Received<T>(T value, Instant at) {
    }
}
