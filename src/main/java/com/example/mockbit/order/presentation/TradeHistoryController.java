package com.example.mockbit.order.presentation;

import com.example.mockbit.common.auth.Login;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.order.application.TradeHistoryService;
import com.example.mockbit.order.application.TradeStatsService;
import com.example.mockbit.order.application.response.TradeHistoryAppResponse;
import com.example.mockbit.order.application.response.TradeStatsAppResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/orders")
public class TradeHistoryController {

    private final TradeHistoryService tradeHistoryService;
    private final TradeStatsService tradeStatsService;

    @GetMapping("/history")
    public ResponseEntity<TradeHistoryAppResponse> history(
            @Login Long userId,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size
    ) {
        TradeHistoryAppResponse response = tradeHistoryService.getHistory(
                userId,
                parse(page, 0),
                parse(size, TradeHistoryService.DEFAULT_SIZE)
        );
        return ResponseEntity.ok(response);
    }

    @GetMapping("/stats")
    public ResponseEntity<TradeStatsAppResponse> stats(
            @Login Long userId,
            @RequestParam(required = false) String days
    ) {
        return ResponseEntity.ok(tradeStatsService.getStats(
                userId, parse(days, TradeStatsService.DEFAULT_DAYS, MockbitErrorCode.INVALID_STATS_CONDITION)));
    }

    private int parse(String value, int defaultValue) {
        return parse(value, defaultValue, MockbitErrorCode.INVALID_PAGE_REQUEST);
    }

    private int parse(String value, int defaultValue, MockbitErrorCode errorCode) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new MockBitException(errorCode);
        }
    }
}
