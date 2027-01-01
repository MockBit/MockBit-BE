package com.example.mockbit.common.exception;

import lombok.Getter;

/**
 * 로그인은 했지만 이 일을 할 권한이 없다. 403으로 답한다.
 */
@Getter
public class ForbiddenException extends RuntimeException {

    private final MockbitErrorCode errorCode;

    public ForbiddenException(MockbitErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    public ForbiddenException(MockbitErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
