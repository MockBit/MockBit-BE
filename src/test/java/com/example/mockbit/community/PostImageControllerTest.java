package com.example.mockbit.community;

import com.example.mockbit.common.auth.config.AuthConfig;
import com.example.mockbit.community.application.PostImageService;
import com.example.mockbit.community.application.PostImageService.PostImageFile;
import com.example.mockbit.community.presentation.PostImageController;
import com.example.mockbit.support.InMemoryLoginSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PostImageController.class)
@Import({AuthConfig.class, InMemoryLoginSessionStore.class})
class PostImageControllerTest {

    private static final String JPEG_NAME = "0123456789abcdef0123456789abcdef.jpg";
    private static final String PNG_NAME = "0123456789abcdef0123456789abcdef.png";

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private PostImageService postImageService;

    @Test
    void 로그인_없이_글_사진을_받고_브라우저가_오래_보관하게_한다() throws Exception {
        when(postImageService.load(JPEG_NAME)).thenReturn(Optional.of(new PostImageFile(new byte[]{1, 2, 3}, "image/jpeg")));
        when(postImageService.load(PNG_NAME)).thenReturn(Optional.of(new PostImageFile(new byte[]{4}, "image/png")));

        mockMvc.perform(get("/api/post-images/" + JPEG_NAME))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(new byte[]{1, 2, 3}))
                .andExpect(header().string("Cache-Control",
                        allOf(containsString("max-age=31536000"), containsString("public"), containsString("immutable"))));
        mockMvc.perform(get("/api/post-images/" + PNG_NAME))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(new byte[]{4}));
    }

    @Test
    void 사진_응답은_다른_형식으로_읽히거나_그_안의_스크립트가_실행되지_않게_막는다() throws Exception {
        when(postImageService.load(JPEG_NAME)).thenReturn(Optional.of(new PostImageFile(new byte[]{1}, "image/jpeg")));

        mockMvc.perform(get("/api/post-images/" + JPEG_NAME))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Security-Policy",
                        allOf(containsString("default-src 'none'"), containsString("sandbox"))));
    }

    @Test
    void 없는_사진은_404다() throws Exception {
        when(postImageService.load(anyString())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/post-images/nothing.jpg"))
                .andExpect(status().isNotFound());
    }
}
