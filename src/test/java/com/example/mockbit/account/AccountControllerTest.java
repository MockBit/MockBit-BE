package com.example.mockbit.account;

import com.example.mockbit.account.application.AccountService;
import com.example.mockbit.account.application.BtcService;
import com.example.mockbit.account.application.PositionService;
import com.example.mockbit.account.application.RechargeService;
import com.example.mockbit.account.application.response.PositionAppResponse;
import com.example.mockbit.account.application.response.RechargeAppResponse;
import com.example.mockbit.account.application.response.RechargeStatusAppResponse;
import com.example.mockbit.account.presentation.AccountController;
import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccountController.class)
@Import(AuthConfig.class)
class AccountControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private AccountService accountService;

    @MockBean
    private BtcService btcService;

    @MockBean
    private RechargeService rechargeService;

    @MockBean
    private PositionService positionService;

    private PositionAppResponse longPosition(String takeProfit, String stopLoss) {
        return new PositionAppResponse("LONG", "0.10000000", "0.03000000", "100000000", "10.00",
                "1000000", "90400000", takeProfit, stopLoss);
    }

    @Test
    void 포지션을_조회하면_판매_가능_수량과_익절_손절가를_함께_돌려준다() throws Exception {
        when(positionService.getPosition(USER_ID)).thenReturn(longPosition("110000000", null));

        mockMvc.perform(get("/api/accounts/position").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position").value("LONG"))
                .andExpect(jsonPath("$.btcAmount").value("0.10000000"))
                .andExpect(jsonPath("$.sellableBtc").value("0.03000000"))
                .andExpect(jsonPath("$.avgEntryPrice").value("100000000"))
                .andExpect(jsonPath("$.leverage").value("10.00"))
                .andExpect(jsonPath("$.margin").value("1000000"))
                .andExpect(jsonPath("$.liquidationPrice").value("90400000"))
                .andExpect(jsonPath("$.takeProfitPrice").value("110000000"))
                .andExpect(jsonPath("$.stopLossPrice").value((Object) null));
    }

    @Test
    void 익절가와_손절가를_설정한다() throws Exception {
        when(positionService.changeTakeProfitAndStopLoss(USER_ID, "110000000", "95000000"))
                .thenReturn(longPosition("110000000", "95000000"));

        mockMvc.perform(put("/api/accounts/position/tp-sl").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"takeProfitPrice\":\"110000000\",\"stopLossPrice\":\"95000000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.takeProfitPrice").value("110000000"))
                .andExpect(jsonPath("$.stopLossPrice").value("95000000"));
    }

    @Test
    void 익절가와_손절가를_null로_보내면_해제한다() throws Exception {
        when(positionService.changeTakeProfitAndStopLoss(USER_ID, null, null)).thenReturn(longPosition(null, null));

        mockMvc.perform(put("/api/accounts/position/tp-sl").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"takeProfitPrice\":null,\"stopLossPrice\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.takeProfitPrice").value((Object) null));

        verify(positionService).changeTakeProfitAndStopLoss(USER_ID, null, null);
    }

    @Test
    void 잘못된_익절가는_400과_이유를_돌려준다() throws Exception {
        when(positionService.changeTakeProfitAndStopLoss(USER_ID, "90000000", null))
                .thenThrow(new MockBitException(MockbitErrorCode.INVALID_TP_SL, "익절가는 현재가보다 높아야 합니다."));

        mockMvc.perform(put("/api/accounts/position/tp-sl").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"takeProfitPrice\":\"90000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_TP_SL"))
                .andExpect(jsonPath("$.message").value("익절가는 현재가보다 높아야 합니다."));
    }

    @Test
    void 포지션이_없으면_익절_손절을_설정할_수_없다() throws Exception {
        when(positionService.changeTakeProfitAndStopLoss(USER_ID, "110000000", null))
                .thenThrow(new MockBitException(MockbitErrorCode.NO_POSITION));

        mockMvc.perform(put("/api/accounts/position/tp-sl").cookie(loginCookie())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"takeProfitPrice\":\"110000000\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NO_POSITION"))
                .andExpect(jsonPath("$.message").value("보유 중인 포지션이 없습니다."));
    }

    @Test
    void 보유_수량_조회는_판매_가능_수량도_돌려준다() throws Exception {
        when(btcService.getBtcBalanceByUserId(USER_ID)).thenReturn("0.10000000");
        when(positionService.getSellableBtc(USER_ID)).thenReturn("0.03000000");

        mockMvc.perform(get("/api/accounts/btc").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.btc").value("0.10000000"))
                .andExpect(jsonPath("$.sellableBtc").value("0.03000000"));
    }

    @Test
    void 로그인하지_않으면_포지션을_보거나_바꿀_수_없다() throws Exception {
        mockMvc.perform(get("/api/accounts/position"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/accounts/position/tp-sl")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"takeProfitPrice\":\"110000000\"}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(positionService);
    }

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    @Test
    void 충전_가능_횟수를_조회한다() throws Exception {
        when(rechargeService.getStatus(USER_ID)).thenReturn(new RechargeStatusAppResponse("1000000", 5, 3));

        mockMvc.perform(get("/api/accounts/recharge").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value("1000000"))
                .andExpect(jsonPath("$.dailyLimit").value(5))
                .andExpect(jsonPath("$.remainingCount").value(3));
    }

    @Test
    void 충전하면_바뀐_잔고와_남은_횟수를_돌려준다() throws Exception {
        when(rechargeService.recharge(USER_ID))
                .thenReturn(new RechargeAppResponse("11000000.00000000", "1000000", 4));

        mockMvc.perform(post("/api/accounts/recharge").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value("11000000.00000000"))
                .andExpect(jsonPath("$.rechargedAmount").value("1000000"))
                .andExpect(jsonPath("$.remainingCount").value(4));
    }

    @Test
    void 하루_한도를_넘으면_400과_에러_코드를_돌려준다() throws Exception {
        when(rechargeService.recharge(USER_ID))
                .thenThrow(new MockBitException(MockbitErrorCode.RECHARGE_LIMIT_EXCEEDED));

        mockMvc.perform(post("/api/accounts/recharge").cookie(loginCookie()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RECHARGE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message").value("오늘 충전 가능 횟수를 모두 사용했습니다."));
    }

    @Test
    void 로그인하지_않으면_충전할_수_없다() throws Exception {
        mockMvc.perform(post("/api/accounts/recharge"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/accounts/recharge"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(rechargeService);
    }
}
