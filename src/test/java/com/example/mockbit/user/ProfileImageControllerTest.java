package com.example.mockbit.user;

import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.user.application.ProfileImageService;
import com.example.mockbit.user.application.ProfileImageService.ProfileImageFile;
import com.example.mockbit.user.presentation.ProfileImageController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProfileImageController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class ProfileImageControllerTest {

    private static final String FILE_NAME = "0123456789abcdef0123456789abcdef.png";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private ProfileImageService profileImageService;

    @Test
    void 로그인_없이_프로필_사진을_받고_브라우저가_오래_보관하게_한다() throws Exception {
        when(profileImageService.load(FILE_NAME, null)).thenReturn(Optional.of(new ProfileImageFile(new byte[]{1, 2, 3}, "image/png", true)));

        mockMvc.perform(get("/api/profile-images/" + FILE_NAME))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}))
                .andExpect(header().string("Cache-Control", containsString("max-age=31536000")))
                .andExpect(header().string("Cache-Control", containsString("immutable")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test
    void 기본_프로필_그림은_SVG로_주고_하루만_보관하게_한다() throws Exception {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        when(profileImageService.load("default-rat.svg", null)).thenReturn(Optional.of(new ProfileImageFile(svg, "image/svg+xml", false)));

        mockMvc.perform(get("/api/profile-images/default-rat.svg"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"))
                .andExpect(content().bytes(svg))
                .andExpect(header().string("Cache-Control",
                        allOf(containsString("max-age=86400"), containsString("public"), not(containsString("immutable")))));
    }

    @Test
    void 사진_응답은_그_안의_스크립트가_실행되지_않게_막는다() throws Exception {
        when(profileImageService.load("default-rat.svg", null))
                .thenReturn(Optional.of(new ProfileImageFile(new byte[]{1}, "image/svg+xml", false)));
        when(profileImageService.load(FILE_NAME, null)).thenReturn(Optional.of(new ProfileImageFile(new byte[]{1}, "image/png", true)));

        for (String fileName : new String[]{"default-rat.svg", FILE_NAME}) {
            mockMvc.perform(get("/api/profile-images/" + fileName))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Content-Security-Policy",
                            allOf(containsString("default-src 'none'"), containsString("sandbox"))));
        }
    }

    @Test
    void 없는_사진은_404다() throws Exception {
        when(profileImageService.load(anyString(), any())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/profile-images/nothing.jpg"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/profile-images/nothing.svg").param("color", "sky"))
                .andExpect(status().isNotFound());
    }

    @Test
    void 주소에_붙인_배경_색상_이름을_그대로_넘겨_그_색으로_칠한_그림을_준다() throws Exception {
        byte[] plain = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        byte[] sky = "<svg xmlns=\"http://www.w3.org/2000/svg\" data-color=\"sky\"/>".getBytes(StandardCharsets.UTF_8);
        when(profileImageService.load("default-rat.svg", null)).thenReturn(Optional.of(new ProfileImageFile(plain, "image/svg+xml", false)));
        when(profileImageService.load("default-rat.svg", "sky")).thenReturn(Optional.of(new ProfileImageFile(sky, "image/svg+xml", false)));

        mockMvc.perform(get("/api/profile-images/default-rat.svg").param("color", "sky"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"))
                .andExpect(content().bytes(sky))
                .andExpect(header().string("Cache-Control",
                        allOf(containsString("max-age=86400"), containsString("public"), not(containsString("immutable")))))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy", containsString("sandbox")));
        mockMvc.perform(get("/api/profile-images/default-rat.svg"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(plain));
    }
}
