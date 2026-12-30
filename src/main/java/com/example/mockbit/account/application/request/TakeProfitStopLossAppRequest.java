package com.example.mockbit.account.application.request;

/**
 * 익절가·손절가 설정 요청. 값이 없으면(null 또는 빈 문자열) 해제한다.
 */
public record TakeProfitStopLossAppRequest(String takeProfitPrice, String stopLossPrice) {
}
