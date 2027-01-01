package com.example.mockbit.community;

import com.example.mockbit.common.auth.application.AuthService;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.community.application.ReportService;
import com.example.mockbit.community.application.request.ReportCreateAppRequest;
import com.example.mockbit.community.application.response.MySuspensionAppResponse;
import com.example.mockbit.community.application.response.ReportCreatedAppResponse;
import com.example.mockbit.community.presentation.ReportController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReportController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class ReportControllerTest {

    private static final Long USER_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @MockBean
    private ReportService reportService;

    private Cookie loginCookie() {
        return new Cookie(authService.getTokenName(), authService.createUserToken(USER_ID));
    }

    @Test
    void 신고_사유_목록은_로그인_없이_읽는다() throws Exception {
        mockMvc.perform(get("/api/community/reports/reasons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons.length()").value(5))
                .andExpect(jsonPath("$.reasons[0].code").value("SPAM"))
                .andExpect(jsonPath("$.reasons[0].label").value("스팸·광고"))
                .andExpect(jsonPath("$.reasons[1].code").value("ABUSE"))
                .andExpect(jsonPath("$.reasons[2].code").value("SEXUAL"))
                .andExpect(jsonPath("$.reasons[3].code").value("FRAUD"))
                .andExpect(jsonPath("$.reasons[4].code").value("OTHER"))
                .andExpect(jsonPath("$.reasons[4].label").value("기타"));

        verifyNoInteractions(reportService);
    }

    @Test
    void 신고하면_201과_함께_신고_번호를_돌려준다() throws Exception {
        when(reportService.report(USER_ID, new ReportCreateAppRequest("POST", 10L, "SPAM", "같은 광고를 계속 올려요")))
                .thenReturn(new ReportCreatedAppResponse(55L));

        mockMvc.perform(post("/api/community/reports").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"POST\",\"targetId\":10,\"reason\":\"SPAM\",\"detail\":\"같은 광고를 계속 올려요\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(55));
    }

    @Test
    void 자세한_내용_없이도_신고할_수_있다() throws Exception {
        when(reportService.report(USER_ID, new ReportCreateAppRequest("USER", 2L, "ABUSE", null)))
                .thenReturn(new ReportCreatedAppResponse(56L));

        mockMvc.perform(post("/api/community/reports").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"USER\",\"targetId\":2,\"reason\":\"ABUSE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(56));
    }

    @Test
    void 받아들일_수_없는_신고는_400과_이유를_돌려준다() throws Exception {
        when(reportService.report(USER_ID, new ReportCreateAppRequest("POST", 10L, "SPAM", null)))
                .thenThrow(new MockBitException(MockbitErrorCode.ALREADY_REPORTED));
        when(reportService.report(USER_ID, new ReportCreateAppRequest("USER", 1L, "SPAM", null)))
                .thenThrow(new MockBitException(MockbitErrorCode.CANNOT_REPORT_SELF));

        mockMvc.perform(post("/api/community/reports").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"POST\",\"targetId\":10,\"reason\":\"SPAM\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ALREADY_REPORTED"))
                .andExpect(jsonPath("$.message").value("이미 신고한 대상입니다. 처리 결과를 기다려주세요."));
        mockMvc.perform(post("/api/community/reports").cookie(loginCookie()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"USER\",\"targetId\":1,\"reason\":\"SPAM\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_REPORT_SELF"));
    }

    @Test
    void 로그인하지_않으면_신고할_수_없고_정지_상태도_볼_수_없다() throws Exception {
        mockMvc.perform(post("/api/community/reports").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"POST\",\"targetId\":10,\"reason\":\"SPAM\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));
        mockMvc.perform(get("/api/community/me/suspension"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("TOKEN_NOT_FOUND"));

        verifyNoInteractions(reportService);
    }

    @Test
    void 내_정지_상태를_알려_준다() throws Exception {
        when(reportService.getMySuspension(USER_ID))
                .thenReturn(new MySuspensionAppResponse(true, false, "2027-01-08T03:00:00Z", "도배"));

        mockMvc.perform(get("/api/community/me/suspension").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(true))
                .andExpect(jsonPath("$.permanent").value(false))
                .andExpect(jsonPath("$.until").value("2027-01-08T03:00:00Z"))
                .andExpect(jsonPath("$.reason").value("도배"));
    }

    @Test
    void 정지가_없으면_정지_아님으로_알려_준다() throws Exception {
        when(reportService.getMySuspension(USER_ID)).thenReturn(MySuspensionAppResponse.none());

        mockMvc.perform(get("/api/community/me/suspension").cookie(loginCookie()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(false))
                .andExpect(jsonPath("$.permanent").value(false))
                .andExpect(jsonPath("$.until").doesNotExist());
    }
}
