package com.example.mockbit.order.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.order.application.response.TradeHistoryAppResponse;
import com.example.mockbit.order.domain.repository.OrderResultRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 매매기록 조회. 체결된 진입·매도·강제 청산을 최신순으로 보여 준다.
 */
@Service
@RequiredArgsConstructor
public class TradeHistoryService {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private final OrderResultRepository orderResultRepository;

    @Transactional(readOnly = true)
    public TradeHistoryAppResponse getHistory(Long userId, int page, int size) {
        if (page < 0 || size < 1) {
            throw new MockBitException(MockbitErrorCode.INVALID_PAGE_REQUEST);
        }
        return TradeHistoryAppResponse.of(
                orderResultRepository.findByUserIdOrderByIdDesc(userId, PageRequest.of(page, Math.min(size, MAX_SIZE))));
    }
}
