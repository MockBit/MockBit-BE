package com.example.mockbit.common.infrastructure.websocket;

import com.example.mockbit.common.infrastructure.kafka.KafkaProducerService;
import com.example.mockbit.market.domain.Market;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PongMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 업비트에서 모든 거래 종목의 체결가를 받아 종목 기호를 키로 시세 토픽에 올린다.
 * 연결을 맺고 끊긴 연결을 다시 잇는 일은 UpbitPriceFeed가 한다. 여기서는 연결이 살아 있는지 알 수 있게
 * 지금의 연결과 마지막으로 무언가를 받은 시각만 기억한다.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class UpbitWebSocketHandler extends TextWebSocketHandler {

    private final KafkaProducerService kafkaProducerService;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${spring.kafka.topic.btc-price}")
    private String priceTopic;

    private volatile WebSocketSession session;
    private volatile Instant lastReceivedAt;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        log.info("업비트 시세에 연결했습니다.");
        this.session = session;
        this.lastReceivedAt = clock.instant();
        try {
            subscribe(session);
        } catch (Exception e) {
            log.error("업비트 시세 구독 요청을 보내지 못했습니다. - Error: {}", e.getMessage());
            close(session);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        lastReceivedAt = clock.instant();
        log.debug("업비트에서 받은 문자 메시지: {}", message.getPayload());
    }

    @Override
    protected void handlePongMessage(WebSocketSession session, PongMessage message) {
        lastReceivedAt = clock.instant();
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        lastReceivedAt = clock.instant();
        try {
            String json = StandardCharsets.UTF_8.decode(message.getPayload()).toString();
            JsonNode ticker = objectMapper.readTree(json);

            Optional<Market> market = Market.findByUpbitCode(ticker.path("code").asText());
            JsonNode tradePriceNode = ticker.get("trade_price");
            if (market.isEmpty() || tradePriceNode == null || !tradePriceNode.isNumber()) {
                return;
            }

            String tradePrice = tradePriceNode.decimalValue().stripTrailingZeros().toPlainString();
            kafkaProducerService.sendMessage(priceTopic, market.get().symbol(), tradePrice);
        } catch (Exception e) {
            log.error("업비트 시세 메시지를 처리하지 못했습니다. - Error: {}", e.getMessage());
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("업비트 시세 연결에서 오류가 났습니다. 연결을 닫습니다. - Error: {}", exception.getMessage());
        close(session);
    }

    /**
     * 다시 잇는 일은 UpbitPriceFeed가 한다. 이 메서드는 웹소켓 입출력 스레드에서 불리므로 여기서 기다리거나 다시 연결하지 않는다.
     */
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        log.warn("업비트 시세 연결이 끊겼습니다. - Status: {}", status);
        if (this.session == session) {
            this.session = null;
        }
    }

    public boolean isConnected() {
        WebSocketSession current = session;
        return current != null && current.isOpen();
    }

    /**
     * 연결된 뒤로(또는 마지막으로 무언가를 받은 뒤로) 아무것도 받지 못한 시간. 연결이 없으면 0이다.
     */
    public Duration silentFor() {
        Instant last = lastReceivedAt;
        if (!isConnected() || last == null) {
            return Duration.ZERO;
        }
        return Duration.between(last, clock.instant());
    }

    /**
     * 구독 요청을 다시 보낸다. 업비트는 그때마다 모든 구독 종목의 현재가를 한 번씩 다시 보내 준다.
     * 그래서 거래가 뜸한 종목의 현재가도 새것으로 유지되고, 답이 오는지로 연결이 살아 있는지도 알 수 있다.
     *
     * @return 요청을 보냈으면 true. 연결이 없거나 보내지 못했으면 false이고, 보내지 못한 연결은 닫는다.
     */
    public boolean requestCurrentPrices() {
        WebSocketSession current = session;
        if (current == null || !current.isOpen()) {
            return false;
        }
        try {
            subscribe(current);
            return true;
        } catch (Exception e) {
            log.warn("업비트에 현재가를 다시 요청하지 못했습니다. 연결을 닫습니다. - Error: {}", e.getMessage());
            close(current);
            return false;
        }
    }

    /** 지금의 연결을 닫는다. 끊긴 것으로 보고 다시 연결할 때 쓴다. */
    public void disconnect() {
        WebSocketSession current = session;
        session = null;
        if (current != null) {
            close(current);
        }
    }

    /** 모든 거래 종목의 체결가(ticker)를 구독하는 메시지 */
    String subscribeMessage() throws Exception {
        List<String> codes = Arrays.stream(Market.values()).map(Market::getUpbitCode).toList();
        return objectMapper.writeValueAsString(List.of(
                Map.of("ticket", "UNIQUE_TICKET"),
                Map.of("type", "ticker", "codes", codes)
        ));
    }

    /** 한 연결에 두 스레드가 동시에 보내지 않게 한다(연결 직후의 구독과 감시 스레드의 재요청). */
    private void subscribe(WebSocketSession target) throws Exception {
        TextMessage message = new TextMessage(subscribeMessage());
        synchronized (target) {
            target.sendMessage(message);
        }
    }

    private void close(WebSocketSession target) {
        if (this.session == target) {
            this.session = null;
        }
        try {
            target.close(CloseStatus.GOING_AWAY);
        } catch (IOException | RuntimeException e) {
            log.debug("업비트 시세 연결을 닫는 중 오류가 났습니다. - Error: {}", e.getMessage());
        }
    }
}
