package com.example.mockbit.common.config;

import com.example.mockbit.account.presentation.TradingConfigController;
import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** API가 요청을 받을 출처는 설정(cors.allowed-origins)에서 읽는다. 배포할 때는 환경 변수 CORS_ALLOWED_ORIGINS로 준다. */
@WebMvcTest(TradingConfigController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
@TestPropertySource(properties = "cors.allowed-origins=https://mockbit.example,https://www.mockbit.example")
class CorsConfigTest {

    private static final String PATH = "/api/trading/config";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void 설정한_출처의_요청에는_그_출처를_허용한다고_답한다() throws Exception {
        mockMvc.perform(get(PATH).header(HttpHeaders.ORIGIN, "https://mockbit.example"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://mockbit.example"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    void 출처를_여러_개_적으면_모두_허용한다() throws Exception {
        mockMvc.perform(get(PATH).header(HttpHeaders.ORIGIN, "https://www.mockbit.example"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://www.mockbit.example"));
    }

    @Test
    void 설정에_없는_출처의_요청은_거절한다() throws Exception {
        mockMvc.perform(get(PATH).header(HttpHeaders.ORIGIN, "https://other.example"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void 설정을_바꾸면_로컬_개발_주소는_더_이상_허용하지_않는다() throws Exception {
        mockMvc.perform(get(PATH).header(HttpHeaders.ORIGIN, "http://localhost:3000"))
                .andExpect(status().isForbidden());
    }

    @Test
    void 사전_요청에도_설정한_출처만_허용한다() throws Exception {
        mockMvc.perform(options(PATH)
                        .header(HttpHeaders.ORIGIN, "https://mockbit.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://mockbit.example"));

        mockMvc.perform(options(PATH)
                        .header(HttpHeaders.ORIGIN, "https://other.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden());
    }
}
