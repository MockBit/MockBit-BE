package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.domain.Market;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 시세 웹소켓(/ws/market). 화면이 보낸 구독 요청을 읽어 MarketStreamBroadcaster에 맡긴다. 로그인하지 않아도 쓸 수 있다.
 * <pre>
 * 화면 → 서버
 *   {"action":"subscribe","symbol":"BTC","channels":["ticker","trade","orderbook"]}
 *   {"action":"unsubscribe","symbol":"BTC","channels":["orderbook"]}   channels를 빼면 그 종목 전부
 *   {"action":"ping"}
 * 서버 → 화면
 *   {"type":"subscribed"|"unsubscribed","symbol":"BTC","channels":[...]}
 *   {"type":"ticker"|"trade"|"orderbook","symbol":"BTC",...}
 *   {"type":"pong"}
 *   {"type":"error","errorCode":"...","message":"..."}   잘못된 요청. 연결은 그대로 둔다.
 * </pre>
 */
@Slf4j
@Component
public class MarketStreamHandler extends TextWebSocketHandler {

    /** 한 화면에 보내는 데 이보다 오래 걸리면 그 연결을 끊는다. 느린 화면 하나가 다른 화면의 시세를 늦추지 않게 한다. */
    static final int SEND_TIME_LIMIT_MS = 3_000;
    static final int SEND_BUFFER_LIMIT_BYTES = 256 * 1024;
    /** 화면이 보내는 요청은 짧다. 이보다 긴 메시지를 보내는 연결은 끊긴다. */
    static final int MAX_REQUEST_BYTES = 2 * 1024;

    /** 톰캣이 한 번의 전송을 기다려 주는 시간(ms)을 정하는 세션 속성. 정하지 않으면 20초다. */
    private static final String TOMCAT_BLOCKING_SEND_TIMEOUT = "org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT";

    private static final String SUBSCRIBE = "subscribe";
    private static final String UNSUBSCRIBE = "unsubscribe";
    private static final String PING = "ping";

    private final MarketStreamBroadcaster broadcaster;
    private final int maxConnections;
    private final ObjectMapper objectMapper = new ObjectMapper();
    /** 세션 ID → 동시 전송을 막는 래퍼로 감싼 세션 */
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    public MarketStreamHandler(
            MarketStreamBroadcaster broadcaster,
            @Value("${mockbit.market-stream.max-connections:2000}") int maxConnections
    ) {
        this.broadcaster = broadcaster;
        this.maxConnections = maxConnections;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        if (sessions.size() >= maxConnections) {
            log.warn("시세 웹소켓 연결이 {}개에 닿아 새 연결을 받지 않습니다.", maxConnections);
            closeQuietly(session, CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        session.setTextMessageSizeLimit(MAX_REQUEST_BYTES);
        limitBlockingSend(session);
        sessions.put(session.getId(),
                new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, SEND_BUFFER_LIMIT_BYTES));
    }

    @Override
    protected void handleTextMessage(WebSocketSession rawSession, TextMessage message) {
        WebSocketSession session = sessions.get(rawSession.getId());
        if (session == null) {
            return;
        }
        try {
            handle(session, read(message.getPayload()));
        } catch (MockBitException e) {
            broadcaster.sendTo(session, MarketStreamMessages.error(e.getErrorCode()));
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        closeQuietly(session, CloseStatus.SERVER_ERROR);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        WebSocketSession removed = sessions.remove(session.getId());
        if (removed != null) {
            broadcaster.remove(removed);
        }
    }

    public int connectionCount() {
        return sessions.size();
    }

    private void handle(WebSocketSession session, Request request) {
        String action = request.action() == null ? "" : request.action().trim();
        switch (action) {
            case SUBSCRIBE -> {
                Set<StreamChannel> channels = channelsOf(request.channels());
                if (channels.isEmpty()) {
                    throw new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST);
                }
                broadcaster.subscribe(session, marketOf(request.symbol()), channels);
            }
            case UNSUBSCRIBE -> {
                Set<StreamChannel> channels = channelsOf(request.channels());
                broadcaster.unsubscribe(session, marketOf(request.symbol()),
                        channels.isEmpty() ? EnumSet.allOf(StreamChannel.class) : channels);
            }
            case PING -> broadcaster.sendTo(session, MarketStreamMessages.pong());
            default -> throw new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST);
        }
    }

    private Request read(String payload) {
        try {
            Request request = objectMapper.readValue(payload, Request.class);
            if (request == null) {
                throw new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST);
            }
            return request;
        } catch (MockBitException e) {
            throw e;
        } catch (Exception e) {
            throw new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST);
        }
    }

    /** 구독할 때는 종목을 꼭 적어야 한다. 빠뜨린 요청을 기본 종목으로 넘겨짚지 않는다. */
    private Market marketOf(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            throw new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST);
        }
        return Market.find(symbol).orElseThrow(() -> new MockBitException(MockbitErrorCode.UNSUPPORTED_MARKET));
    }

    private Set<StreamChannel> channelsOf(List<String> keys) {
        Set<StreamChannel> channels = EnumSet.noneOf(StreamChannel.class);
        if (keys == null) {
            return channels;
        }
        for (String key : keys) {
            channels.add(StreamChannel.find(key)
                    .orElseThrow(() -> new MockBitException(MockbitErrorCode.INVALID_STREAM_REQUEST)));
        }
        return channels;
    }

    /**
     * 받는 쪽이 멈춘 연결에 보내다가 보내는 스레드가 오래 붙잡히지 않게, 한 번의 전송을 기다리는 시간을 줄인다.
     * 그 시간이 지나면 전송이 실패하고, 실패한 연결은 MarketStreamBroadcaster가 닫는다.
     */
    private void limitBlockingSend(WebSocketSession session) {
        if (session instanceof NativeWebSocketSession nativeSession) {
            jakarta.websocket.Session raw = nativeSession.getNativeSession(jakarta.websocket.Session.class);
            if (raw != null) {
                raw.getUserProperties().put(TOMCAT_BLOCKING_SEND_TIMEOUT, (long) SEND_TIME_LIMIT_MS);
            }
        }
    }

    private void closeQuietly(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (Exception ignored) {
            // 이미 닫힌 연결
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Request(String action, String symbol, List<String> channels) {
    }
}
