package com.example.mockbit.account;

import com.example.mockbit.account.presentation.TradingConfigController;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TradingConfigController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class TradingConfigControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 거래_규칙은_로그인하지_않아도_조회할_수_있다() throws Exception {
        mockMvc.perform(get("/api/trading/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maintenanceMarginRate").value("0.004"))
                .andExpect(jsonPath("$.maxLeverage").value(100))
                .andExpect(jsonPath("$.minOrderPrice").value("5000"))
                .andExpect(jsonPath("$.liquidationWarningRatio").value("80"));
    }

    @Test
    void 거래할_수_있는_종목과_기본_종목을_알려_준다() throws Exception {
        mockMvc.perform(get("/api/trading/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultSymbol").value("BTC"))
                .andExpect(jsonPath("$.markets[0].symbol").value("BTC"))
                .andExpect(jsonPath("$.markets[0].name").value("비트코인"))
                .andExpect(jsonPath("$.markets[0].upbitCode").value("KRW-BTC"));
    }
}
