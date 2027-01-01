package com.example.mockbit.order;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.order.application.OrderService;
import com.example.mockbit.order.application.request.BuyLimitOrderAppRequest;
import com.example.mockbit.order.application.request.CancelLimitOrderAppRequest;
import com.example.mockbit.order.application.request.SellLimitOrderAppRequest;
import com.example.mockbit.order.application.response.BuyLimitOrderAppResponse;
import com.example.mockbit.order.application.response.CancelLimitOrderAppResponse;
import com.example.mockbit.order.application.response.PendingLimitOrdersAppResponse;
import com.example.mockbit.order.application.response.SellLimitOrderAppResponse;
import com.example.mockbit.order.domain.Order;
import com.example.mockbit.order.presentation.OrderController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class OrderControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private OrderService orderService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    private Order pendingOrder() {
        return Order.builder()
                .id("7").price("95000000").userId(USER_ID).orderedAt("2025-01-01T00:00:00Z")
                .marketPrice("100000000").orderPrice("1000000").leverage(10).position("LONG").sellOrBuy("BUY")
                .build();
    }

    @Test
    void 지정가_매수_요청을_처리한다() throws Exception {
        when(orderService.executeBuyLimitOrder(eq(USER_ID), any(BuyLimitOrderAppRequest.class)))
                .thenReturn(BuyLimitOrderAppResponse.of(pendingOrder()));

        mockMvc.perform(post("/api/limit/orders/buy")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"price":"95000000","orderPrice":"1000000","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("7"))
                .andExpect(jsonPath("$.price").value("95000000"))
                .andExpect(jsonPath("$.marketPrice").value("100000000"));
    }

    @Test
    void 지정가_매도_요청을_처리한다() throws Exception {
        when(orderService.executeSellLimitOrder(eq(USER_ID), any(SellLimitOrderAppRequest.class)))
                .thenReturn(SellLimitOrderAppResponse.of(pendingOrder()));

        mockMvc.perform(post("/api/limit/orders/sell")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"price":"110000000","quantity":"0.1","position":"LONG","sellOrBuy":"SELL"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("7"));
    }

    @Test
    void 미체결_주문_목록을_돌려준다() throws Exception {
        when(orderService.findOrderByUserId(USER_ID))
                .thenReturn(PendingLimitOrdersAppResponse.of(List.of(pendingOrder())));

        mockMvc.perform(get("/api/limit/orders/pending/orders").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orders.length()").value(1))
                .andExpect(jsonPath("$.orders[0].id").value("7"));
    }

    @Test
    void 미체결_주문이_없으면_본문_없이_200으로_응답한다() throws Exception {
        when(orderService.findOrderByUserId(USER_ID)).thenReturn(null);

        mockMvc.perform(get("/api/limit/orders/pending/orders").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(content().string(""));
    }

    @Test
    void 지정가_주문을_취소한다() throws Exception {
        when(orderService.deleteOrderByOrderId(eq(USER_ID), any(CancelLimitOrderAppRequest.class)))
                .thenReturn(CancelLimitOrderAppResponse.of("7"));

        mockMvc.perform(delete("/api/limit/orders/cancel/orders")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"7"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value("7"));
    }

    @Test
    void 최소_주문_금액_미만의_지정가_매수는_그_사유를_에러_코드로_알려준다() throws Exception {
        mockMvc.perform(post("/api/limit/orders/buy")
                        .cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"price":"95000000","orderPrice":"4999","leverage":10,"position":"LONG","sellOrBuy":"BUY"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_LIMIT"));

        verifyNoInteractions(orderService);
    }

    @Test
    void 로그인하지_않으면_미체결_주문을_조회할_수_없다() throws Exception {
        mockMvc.perform(get("/api/limit/orders/pending/orders"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ONLY_FOR_MEMBER"));
    }

    @Test
    void 토큰이_틀리면_로그인이_필요하다고_답한다() throws Exception {
        mockMvc.perform(get("/api/limit/orders/pending/orders").cookie(new Cookie(authService.getTokenName(), "broken")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("ONLY_FOR_MEMBER"));

        verifyNoInteractions(orderService);
    }

    @Test
    void 로그아웃했거나_끊긴_로그인의_토큰이면_로그인이_만료됐다고_알린다() throws Exception {
        Cookie cookie = loginCookie();
        authService.logout(cookie.getValue());

        mockMvc.perform(get("/api/limit/orders/pending/orders").cookie(cookie))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("LOGIN_SESSION_EXPIRED"));

        verifyNoInteractions(orderService);
    }
}
