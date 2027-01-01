package com.example.mockbit.market.presentation.stream;

import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.domain.MarketTicker;
import com.example.mockbit.market.domain.MarketTrade;
import com.example.mockbit.market.domain.OrderBookSnapshot;
import com.example.mockbit.market.domain.TradeSide;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 시세 웹소켓 테스트에서 함께 쓰는 가짜 세션과 시세.
 */
final class StreamTestSupport {

    static final Instant AT = Instant.parse("2027-01-01T13:27:52Z");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private StreamTestSupport() {
    }

    static WebSocketSession openSession(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    /** 세션이 지금까지 받은 메시지. 받은 순서대로다. */
    static List<JsonNode> received(WebSocketSession session) {
        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        try {
            verify(session, atLeast(0)).sendMessage(captor.capture());
            List<JsonNode> messages = new ArrayList<>();
            for (TextMessage message : captor.getAllValues()) {
                messages.add(MAPPER.readTree(message.getPayload()));
            }
            return messages;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static List<String> receivedTypes(WebSocketSession session) {
        return received(session).stream().map(message -> message.path("type").asText()).toList();
    }

    static MarketTicker ticker(String price) {
        return new MarketTicker(Market.BTC, new BigDecimal(price), new BigDecimal("0.001243483"), new BigDecimal("83000"),
                new BigDecimal("66716000"), new BigDecimal("67069000"), new BigDecimal("66372000"), new BigDecimal("66748000"),
                new BigDecimal("1344.48355016"), new BigDecimal("89933590483.29787"), AT);
    }

    static MarketTrade trade(String price, String volume) {
        return new MarketTrade(Market.BTC, new BigDecimal(price), new BigDecimal(volume), TradeSide.BUY, AT);
    }

    static OrderBookSnapshot orderBook(String bestAsk, String bestBid) {
        return new OrderBookSnapshot(Market.BTC,
                List.of(new OrderBookSnapshot.Level(new BigDecimal(bestAsk), new BigDecimal("0.15018503"))),
                List.of(new OrderBookSnapshot.Level(new BigDecimal(bestBid), new BigDecimal("0.02990609"))),
                new BigDecimal("4.80227971"), new BigDecimal("4.82012659"), AT);
    }
}
