package com.example.mockbit.common.exception;

import jakarta.persistence.NoResultException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 사진을 붙여 글을 쓰는 주소 */
    private static final String POST_UPLOAD_PATH = "/api/community/posts";

    private static final String LOG_FORMAT = """
            \n\t{
                "Request URI": "{} {}",
                "RequestBody": {},
                "Error Message": "{}"
            \t}
            """;

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> authenticationException(HttpServletRequest req, AuthenticationException e) {
        log.warn(LOG_FORMAT, req.getMethod(), req.getRequestURI(), getRequestBody(req), e.getMessage(), e);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ErrorResponse.of(e.getErrorCode()));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> forbiddenException(HttpServletRequest req, ForbiddenException e) {
        log.warn("{} {} - {}", req.getMethod(), req.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
    }

    @ExceptionHandler(ServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> serviceUnavailableException(HttpServletRequest req, ServiceUnavailableException e) {
        log.warn("{} {} - {}", req.getMethod(), req.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> noResourceException(HttpRequestMethodNotSupportedException e) {
        log.warn(e.getMessage(), e);
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.REQUEST_METHOD_NOT_SUPPORTED));
    }

    @ExceptionHandler(NoResultException.class)
    public ResponseEntity<ErrorResponse> noResourceException(NoResultException e) {
        log.warn(e.getMessage(), e);
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.NO_RESOURCE_REQUEST));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> httpMessageNotReadableException(HttpMessageNotReadableException e) {
        log.warn(e.getMessage(), e);
        // 요청 record 생성자에서 던진 검증 예외는 그 에러 코드를 그대로 돌려준다.
        if (e.getMostSpecificCause() instanceof MockBitException mockBitException) {
            return ResponseEntity.badRequest()
                    .body(ErrorResponse.of(mockBitException.getErrorCode(), mockBitException.getMessage()));
        }
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.REQUEST_NOT_READABLE));
    }

    /**
     * 올린 파일이 서버가 받는 한도를 넘었다. 무엇을 올리던 요청인지에 따라 오류 코드를 고른다.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> maxUploadSizeExceededException(HttpServletRequest req, MaxUploadSizeExceededException e) {
        log.warn(e.getMessage());
        String uri = req.getRequestURI();
        MockbitErrorCode errorCode = uri != null && uri.startsWith(POST_UPLOAD_PATH)
                ? MockbitErrorCode.POST_IMAGE_TOO_LARGE
                : MockbitErrorCode.PROFILE_IMAGE_TOO_LARGE;
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(errorCode, "파일이 너무 큽니다."));
    }

    /**
     * 파일 올리기 요청의 형식이 틀렸다.
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponse> multipartException(MultipartException e) {
        log.warn(e.getMessage());
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.REQUEST_NOT_READABLE));
    }

    /**
     * 주소나 질의 값의 형식이 틀렸다. 예: 숫자 자리에 글자.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> methodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e) {
        log.warn(e.getMessage());
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.REQUEST_NOT_READABLE));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        log.warn(e.getMessage(), e);
        String errorMessage = e.getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .collect(Collectors.joining(", "));

        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(MockbitErrorCode.REQUEST_EMPTY, errorMessage));
    }

    @ExceptionHandler(MockBitException.class)
    public ResponseEntity<ErrorResponse> mockbitException(HttpServletRequest request, MockBitException e) {
        log.warn(LOG_FORMAT, request.getMethod(), request.getRequestURI(), getRequestBody(request), e.getMessage(), e);
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(HttpServletRequest request, Exception e) {
        log.error(LOG_FORMAT, request.getMethod(), request.getRequestURI(), getRequestBody(request), e.getMessage(), e);
        return ResponseEntity.internalServerError()
                .body(ErrorResponse.of(MockbitErrorCode.INTERNAL_SERVER_ERROR));
    }

    private String getRequestBody(HttpServletRequest request) {
        try (BufferedReader reader = request.getReader()) {
            return reader.lines().collect(Collectors.joining(System.lineSeparator() + "\t"));
        } catch (IOException e) {
            log.error("Failed to read request body", e);
            return "";
        }
    }
}
