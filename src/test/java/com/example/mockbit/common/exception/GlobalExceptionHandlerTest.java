package com.example.mockbit.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private ResponseEntity<ErrorResponse> tooLarge(String method, String uri) {
        return handler.maxUploadSizeExceededException(
                new MockHttpServletRequest(method, uri), new MaxUploadSizeExceededException(1024));
    }

    @Test
    void 한도를_넘은_파일은_무엇을_올리던_요청인지에_맞는_오류_코드로_답한다() {
        ResponseEntity<ErrorResponse> post = tooLarge("POST", "/api/community/posts");
        ResponseEntity<ErrorResponse> profile = tooLarge("PUT", "/api/users/me/profile-image");

        assertThat(post.getStatusCode().value()).isEqualTo(400);
        assertThat(post.getBody()).isEqualTo(new ErrorResponse("POST_IMAGE_TOO_LARGE", "파일이 너무 큽니다."));
        assertThat(profile.getStatusCode().value()).isEqualTo(400);
        assertThat(profile.getBody()).isEqualTo(new ErrorResponse("PROFILE_IMAGE_TOO_LARGE", "파일이 너무 큽니다."));
    }
}
