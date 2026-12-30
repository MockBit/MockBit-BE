package com.example.mockbit.order.application.response;

import com.example.mockbit.order.domain.OrderResult;
import org.springframework.data.domain.Page;

import java.util.List;

public record TradeHistoryAppResponse(
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        List<TradeAppResponse> trades
) {

    public static TradeHistoryAppResponse of(Page<OrderResult> results) {
        return new TradeHistoryAppResponse(
                results.getNumber(),
                results.getSize(),
                results.getTotalElements(),
                results.getTotalPages(),
                results.hasNext(),
                results.getContent().stream().map(TradeAppResponse::of).toList()
        );
    }
}
