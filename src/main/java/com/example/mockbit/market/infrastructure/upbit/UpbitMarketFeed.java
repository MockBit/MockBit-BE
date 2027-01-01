package com.example.mockbit.market.infrastructure.upbit;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 업비트 시세(현재가·체결·호가) 연결을 맺고, 끊기거나 멈추면 다시 잇는다.
 * <p>
 * 시세가 멈추면 현재가가 옛 값에 머물러 청산·익절·손절·지정가 체결이 모두 서 버린다. 그래서 짧은 간격으로 연결을 살핀다.
 * <ul>
 *   <li>연결이 없으면 다시 연결한다. 실패하면 간격을 늘려 가며(최대 MAX_RETRY_DELAY) 될 때까지 되풀이한다.</li>
 *   <li>연결돼 있으면 REFRESH_INTERVAL마다 구독을 다시 요청한다. 거래가 뜸해도 현재가가 새것으로 유지된다.</li>
 *   <li>연결돼 있는데 STALL_TIMEOUT 동안 아무것도 오지 않으면 죽은 연결로 보고 닫은 뒤 다시 연결한다.
 *       (통신이 조용히 끊기면 닫혔다는 알림조차 오지 않는다.)</li>
 * </ul>
 */
@Slf4j
@Component
@UpbitSource
public class UpbitMarketFeed {

    static final Duration WATCH_INTERVAL = Duration.ofSeconds(2);
    static final Duration REFRESH_INTERVAL = Duration.ofSeconds(10);
    static final Duration STALL_TIMEOUT = Duration.ofSeconds(25);
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    static final Duration MAX_RETRY_DELAY = Duration.ofSeconds(10);

    private final UpbitWebSocketHandler handler;
    private final WebSocketClient client;
    private final Clock clock;
    private final String url;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "upbit-market-feed");
        thread.setDaemon(true);
        return thread;
    });

    // 아래 값들은 감시 스레드(watch)만 읽고 쓴다.
    private CompletableFuture<WebSocketSession> connecting;
    private Instant connectStartedAt;
    private Instant nextAttemptAt = Instant.EPOCH;
    private Instant lastRefreshAt = Instant.EPOCH;
    private int failedAttempts;

    @Autowired
    public UpbitMarketFeed(
            UpbitWebSocketHandler handler,
            Clock clock,
            @Value("${mockbit.market-data.upbit.websocket-url:wss://api.upbit.com/websocket/v1}") String url
    ) {
        this(handler, new StandardWebSocketClient(), clock, url);
    }

    UpbitMarketFeed(UpbitWebSocketHandler handler, WebSocketClient client, Clock clock, String url) {
        this.handler = handler;
        this.client = client;
        this.clock = clock;
        this.url = url;
    }

    @PostConstruct
    void start() {
        scheduler.scheduleWithFixedDelay(this::watch, 0, WATCH_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
        handler.disconnect();
    }

    /**
     * 연결을 한 번 살핀다. 어떤 오류가 나도 밖으로 던지지 않는다(던지면 감시가 멈춘다).
     */
    void watch() {
        try {
            Instant now = clock.instant();
            if (handler.isConnected()) {
                watchConnected(now);
            } else {
                watchDisconnected(now);
            }
        } catch (Throwable e) {
            log.error("업비트 시세 연결을 살피는 중 오류가 났습니다. - Error: {}", e.getMessage(), e);
        }
    }

    private void watchConnected(Instant now) {
        failedAttempts = 0;
        connecting = null;

        Duration silent = handler.silentFor();
        if (silent.compareTo(STALL_TIMEOUT) > 0) {
            log.warn("업비트 시세가 {}초 동안 오지 않아 다시 연결합니다.", silent.toSeconds());
            handler.disconnect();
            connect(now);
            return;
        }
        if (Duration.between(lastRefreshAt, now).compareTo(REFRESH_INTERVAL) >= 0) {
            lastRefreshAt = now;
            handler.resubscribe();
        }
    }

    private void watchDisconnected(Instant now) {
        if (connecting != null && !connecting.isDone()) {
            if (Duration.between(connectStartedAt, now).compareTo(CONNECT_TIMEOUT) < 0) {
                return;
            }
            log.warn("업비트 시세 연결이 {}초 안에 맺어지지 않아 그만둡니다.", CONNECT_TIMEOUT.toSeconds());
            connecting.cancel(true);
            connecting = null;
        }
        if (!now.isBefore(nextAttemptAt)) {
            connect(now);
        }
    }

    private void connect(Instant now) {
        failedAttempts++;
        nextAttemptAt = now.plus(retryDelay(failedAttempts));
        connectStartedAt = now;
        lastRefreshAt = now;
        try {
            connecting = client.execute(handler, url);
            connecting.whenComplete((session, error) -> {
                if (error != null) {
                    log.warn("업비트 시세에 연결하지 못했습니다. 다시 시도합니다. - Error: {}", error.getMessage());
                }
            });
        } catch (RuntimeException e) {
            connecting = null;
            log.warn("업비트 시세 연결을 시작하지 못했습니다. 다시 시도합니다. - Error: {}", e.getMessage());
        }
    }

    /** 2초, 4초, 8초, 그다음부터는 MAX_RETRY_DELAY. 시세가 멈춘 동안에는 청산도 멈추므로 오래 쉬지 않는다. */
    static Duration retryDelay(int attempt) {
        long seconds = 1L << Math.min(Math.max(attempt, 1), 4);
        Duration delay = Duration.ofSeconds(seconds);
        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }
}
