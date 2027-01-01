package com.example.mockbit.common.exception;

import lombok.Getter;

/**
 * 요청은 맞지만 지금은 처리할 수 없다(바깥 서비스에서 받아오지 못했을 때 등). 503으로 답하고, 잠시 뒤 다시 요청하면 된다.
 */
@Getter
public class ServiceUnavailableException extends RuntimeException {

    private final MockbitErrorCode errorCode;

    public ServiceUnavailableException(MockbitErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public ServiceUnavailableException(MockbitErrorCode errorCode, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }
}
