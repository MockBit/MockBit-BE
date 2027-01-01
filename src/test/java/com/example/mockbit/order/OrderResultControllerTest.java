package com.example.mockbit.order;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.order.application.OrderResultService;
import com.example.mockbit.order.application.request.BuyMarketOrderAppRequest;
import com.example.mockbit.order.application.request.SellMarketOrderAppRequest;
import com.example.mockbit.order.application.response.BuyMarketOrderAppResponse;
import com.example.mockbit.order.application.response.SellMarketOrderAppResponse;
import com.example.mockbit.order.presentation.OrderResultController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderResultController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class OrderResultControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private OrderResultService orderResultService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    @Test
    void 로그인한_사용자의_시장가_매수_요청을_처리한다() throws Exception {
        when(orderResultService.executeBuyMarketOrder(eq(USER_ID), any(BuyMarketOrderAppRequest.class)))
                .thenReturn(new BuyMarketOrderAppResponse(
                        10L, "BTC", "100000000", USER_ID, "2025-01-01T00:00:00Z", "100000000", "1000000", 10, "LONG", "BUY"));

        mockMvc.perform(post("/api/market/orders/buy")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderPrice":"1000000","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.price").value("100000000"))
                .andExpect(jsonPath("$.orderPrice").value("1000000"))
                .andExpect(jsonPath("$.leverage").value(10))
                .andExpect(jsonPath("$.position").value("LONG"))
                .andExpect(jsonPath("$.sellOrBuy").value("BUY"));
    }

    @Test
    void 로그인한_사용자의_시장가_매도_요청을_처리한다() throws Exception {
        when(orderResultService.executeSellMarketOrder(eq(USER_ID), any(SellMarketOrderAppRequest.class)))
                .thenReturn(new SellMarketOrderAppResponse(
                        11L, "BTC", "100000000", USER_ID, "2025-01-01T00:00:00Z", "100000000", "10000000", 0, "LONG", "SELL"));

        mockMvc.perform(post("/api/market/orders/sell")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":"0.1","position":"LONG","sellOrBuy":"SELL"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderPrice").value("10000000"))
                .andExpect(jsonPath("$.sellOrBuy").value("SELL"));
    }

    @Test
    void 로그인하지_않으면_주문할_수_없다() throws Exception {
        mockMvc.perform(post("/api/market/orders/buy")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderPrice":"1000000","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ONLY_FOR_MEMBER"));

        verifyNoInteractions(orderResultService);
    }

    @Test
    void 최소_주문_금액_미만이면_그_사유를_에러_코드로_알려준다() throws Exception {
        mockMvc.perform(post("/api/market/orders/buy")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderPrice":"1000","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_LIMIT"))
                .andExpect(jsonPath("$.message").value(MockbitErrorCode.REQUEST_LIMIT.getMessage()));

        verifyNoInteractions(orderResultService);
    }

    @Test
    void 서비스에서_거부한_주문은_해당_에러_코드로_응답한다() throws Exception {
        when(orderResultService.executeBuyMarketOrder(eq(USER_ID), any(BuyMarketOrderAppRequest.class)))
                .thenThrow(new MockBitException(MockbitErrorCode.NOT_ENOUGH_BALANCE));

        mockMvc.perform(post("/api/market/orders/buy")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderPrice":"1000000","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NOT_ENOUGH_BALANCE"));
    }
}
