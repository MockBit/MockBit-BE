package com.example.mockbit.market;

import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.exception.ServiceUnavailableException;
import com.example.mockbit.market.application.CandleService;
import com.example.mockbit.market.application.response.CandlesAppResponse;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.market.presentation.MarketController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MarketController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class MarketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CandleService candleService;

    private static Candle candle(String startedAt, String close, String volume) {
        return new Candle(Instant.parse(startedAt), new BigDecimal("66842000"), new BigDecimal("66876000"),
                new BigDecimal("66826000"), new BigDecimal(close), new BigDecimal(volume));
    }

    @Test
    void 캔들은_로그인하지_않아도_조회할_수_있다() throws Exception {
        when(candleService.getCandles("BTC", "15", "1798809300000", "2")).thenReturn(CandlesAppResponse.of(
                Market.BTC, CandleUnit.MINUTE_15,
                List.of(candle("2027-01-01T12:45:00Z", "66842000", "8.1"), candle("2027-01-01T13:00:00Z", "66831000", "5.16301643")),
                true));

        mockMvc.perform(get("/api/markets/BTC/candles").param("unit", "15").param("before", "1798809300000").param("count", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BTC"))
                .andExpect(jsonPath("$.unit").value("15"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.candles.length()").value(2))
                .andExpect(jsonPath("$.candles[0].timestamp").value(Instant.parse("2027-01-01T12:45:00Z").toEpochMilli()))
                .andExpect(jsonPath("$.candles[1].timestamp").value(Instant.parse("2027-01-01T13:00:00Z").toEpochMilli()))
                .andExpect(jsonPath("$.candles[1].open").value(66842000))
                .andExpect(jsonPath("$.candles[1].high").value(66876000))
                .andExpect(jsonPath("$.candles[1].low").value(66826000))
                .andExpect(jsonPath("$.candles[1].close").value(66831000))
                .andExpect(jsonPath("$.candles[1].volume").value(5.16301643));
    }

    @Test
    void 값은_지수_표기_없이_숫자로_내보낸다() throws Exception {
        // 뒤의 0을 뗀 6.6842E+7이나 1E-8 같은 값도 그대로 풀어 쓴다.
        when(candleService.getCandles(any(), any(), any(), any())).thenReturn(CandlesAppResponse.of(
                Market.BTC, CandleUnit.MINUTE_1,
                List.of(new Candle(Instant.parse("2027-01-01T13:00:00Z"),
                        new BigDecimal("66842000.0").stripTrailingZeros(), new BigDecimal("6.69E+7"),
                        new BigDecimal("66826000"), new BigDecimal("66831000"), new BigDecimal("0.00000001"))),
                false));

        String body = mockMvc.perform(get("/api/markets/BTC/candles").param("unit", "1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .contains("\"open\":66842000,")
                .contains("\"high\":66900000,")
                .contains("\"volume\":0.00000001")
                .doesNotContain("E+").doesNotContain("E-");
    }

    @Test
    void 조회_조건을_적지_않으면_비운_채로_넘긴다() throws Exception {
        when(candleService.getCandles("BTC", "15", null, null))
                .thenReturn(CandlesAppResponse.of(Market.BTC, CandleUnit.MINUTE_15, List.of(), false));

        mockMvc.perform(get("/api/markets/BTC/candles").param("unit", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candles.length()").value(0))
                .andExpect(jsonPath("$.hasMore").value(false));

        verify(candleService).getCandles("BTC", "15", null, null);
    }

    @Test
    void 조회_조건이_틀리면_400이다() throws Exception {
        when(candleService.getCandles(any(), any(), any(), any()))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST));

        mockMvc.perform(get("/api/markets/BTC/candles").param("unit", "7"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CANDLE_REQUEST"));
    }

    @Test
    void 모르는_종목이면_400이다() throws Exception {
        when(candleService.getCandles(any(), any(), any(), any()))
                .thenThrow(new MockBitException(MockbitErrorCode.UNSUPPORTED_MARKET));

        mockMvc.perform(get("/api/markets/NOPE/candles").param("unit", "15"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MARKET"));
    }

    @Test
    void 거래소에서_받아오지_못하면_503이다() throws Exception {
        when(candleService.getCandles(any(), any(), any(), any()))
                .thenThrow(new ServiceUnavailableException(MockbitErrorCode.MARKET_DATA_UNAVAILABLE));

        mockMvc.perform(get("/api/markets/BTC/candles").param("unit", "15"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("MARKET_DATA_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("시세 데이터를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요."));
    }
}
