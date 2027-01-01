package com.example.mockbit.order;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.order.application.TradeHistoryService;
import com.example.mockbit.order.application.TradeStatsService;
import com.example.mockbit.order.application.response.TradeAppResponse;
import com.example.mockbit.order.application.response.TradeHistoryAppResponse;
import com.example.mockbit.order.application.response.TradeStatsAppResponse;
import com.example.mockbit.order.presentation.TradeHistoryController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TradeHistoryController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class TradeHistoryControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private TradeHistoryService tradeHistoryService;

    @MockBean
    private TradeStatsService tradeStatsService;

    private TradeStatsAppResponse stats(int days) {
        return new TradeStatsAppResponse(days,
                new TradeStatsAppResponse.Summary("1250000", 12, 7, 4, "63.64", "104167", "800000", "-1000000", 1),
                List.of(
                        new TradeStatsAppResponse.Daily("2026-12-30", "-200000", "-200000", 1),
                        new TradeStatsAppResponse.Daily("2026-12-31", "1450000", "1250000", 11)
                ));
    }

    @Test
    void 거래_통계는_기간을_주지_않으면_최근_30일이다() throws Exception {
        when(tradeStatsService.getStats(USER_ID, 30)).thenReturn(stats(30));

        mockMvc.perform(get("/api/orders/stats").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(30))
                .andExpect(jsonPath("$.summary.realizedProfit").value("1250000"))
                .andExpect(jsonPath("$.summary.closedCount").value(12))
                .andExpect(jsonPath("$.summary.winCount").value(7))
                .andExpect(jsonPath("$.summary.lossCount").value(4))
                .andExpect(jsonPath("$.summary.winRate").value("63.64"))
                .andExpect(jsonPath("$.summary.averageProfit").value("104167"))
                .andExpect(jsonPath("$.summary.bestProfit").value("800000"))
                .andExpect(jsonPath("$.summary.worstProfit").value("-1000000"))
                .andExpect(jsonPath("$.summary.liquidationCount").value(1))
                .andExpect(jsonPath("$.daily.length()").value(2))
                .andExpect(jsonPath("$.daily[1].date").value("2026-12-31"))
                .andExpect(jsonPath("$.daily[1].realizedProfit").value("1450000"))
                .andExpect(jsonPath("$.daily[1].cumulativeProfit").value("1250000"))
                .andExpect(jsonPath("$.daily[1].closedCount").value(11));
    }

    @Test
    void 거래_통계의_기간을_지정할_수_있다() throws Exception {
        when(tradeStatsService.getStats(USER_ID, 7)).thenReturn(stats(7));

        mockMvc.perform(get("/api/orders/stats").param("days", "7").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days").value(7));
    }

    @Test
    void 잘못된_통계_기간은_400과_에러_코드를_돌려준다() throws Exception {
        when(tradeStatsService.getStats(USER_ID, 0))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_STATS_CONDITION));

        mockMvc.perform(get("/api/orders/stats").param("days", "0").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATS_CONDITION"));
        mockMvc.perform(get("/api/orders/stats").param("days", "week").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATS_CONDITION"))
                .andExpect(jsonPath("$.message").value("올바르지 않은 통계 조회 조건입니다."));
    }

    @Test
    void 로그인하지_않으면_거래_통계를_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/orders/stats"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tradeStatsService);
    }

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    private TradeHistoryAppResponse history() {
        return new TradeHistoryAppResponse(0, 20, 2, 1, false, List.of(
                new TradeAppResponse(41L, "BTC", "2026-12-30T00:15:10Z", "MARKET", "SELL", "LONG",
                        "65175000", "0.15337423", "1000000", null, "-3834"),
                new TradeAppResponse(40L, "BTC", "2026-12-30T00:14:02Z", "MARKET", "BUY", "LONG",
                        "65200000", "0.15337423", "1000000", 10, null)
        ));
    }

    @Test
    void 로그인한_사용자의_매매기록을_돌려준다() throws Exception {
        when(tradeHistoryService.getHistory(USER_ID, 0, 20)).thenReturn(history());

        mockMvc.perform(get("/api/orders/history").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.trades.length()").value(2))
                .andExpect(jsonPath("$.trades[0].id").value(41))
                .andExpect(jsonPath("$.trades[0].sellOrBuy").value("SELL"))
                .andExpect(jsonPath("$.trades[0].realizedProfit").value("-3834"))
                .andExpect(jsonPath("$.trades[0].leverage").value((Object) null))
                .andExpect(jsonPath("$.trades[1].leverage").value(10))
                .andExpect(jsonPath("$.trades[1].realizedProfit").value((Object) null));
    }

    @Test
    void 페이지와_크기를_그대로_전달한다() throws Exception {
        when(tradeHistoryService.getHistory(USER_ID, 2, 5)).thenReturn(
                new TradeHistoryAppResponse(2, 5, 11, 3, false, List.of()));

        mockMvc.perform(get("/api/orders/history").param("page", "2").param("size", "5").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.trades").isEmpty());

        verify(tradeHistoryService).getHistory(USER_ID, 2, 5);
    }

    @Test
    void 숫자가_아닌_페이지_값은_400으로_거부한다() throws Exception {
        mockMvc.perform(get("/api/orders/history").param("page", "first").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE_REQUEST"));
        mockMvc.perform(get("/api/orders/history").param("size", "2.5").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE_REQUEST"));

        verifyNoInteractions(tradeHistoryService);
    }

    @Test
    void 범위를_벗어난_페이지_값은_400과_에러_코드를_돌려준다() throws Exception {
        when(tradeHistoryService.getHistory(USER_ID, -1, 20))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_PAGE_REQUEST));

        mockMvc.perform(get("/api/orders/history").param("page", "-1").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE_REQUEST"))
                .andExpect(jsonPath("$.message").value("올바르지 않은 페이지 요청입니다."));
    }

    @Test
    void 로그인하지_않으면_매매기록을_볼_수_없다() throws Exception {
        mockMvc.perform(get("/api/orders/history"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(tradeHistoryService);
    }
}
