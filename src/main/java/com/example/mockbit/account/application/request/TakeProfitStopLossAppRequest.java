package com.example.mockbit.account.application.request;

/**
 * 익절가·손절가 설정 요청. 값이 없으면(null 또는 빈 문자열) 해제한다.
 *
 * @param symbol 종목 기호. 없으면 기본 종목(BTC)
 */
public record TakeProfitStopLossAppRequest(String symbol, String takeProfitPrice, String stopLossPrice) {
}
