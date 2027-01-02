package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.exception.ServiceUnavailableException;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class UpbitCandleClientTest {

    private static final String BASE_URL = "https://upbit.test/v1";

    /** 업비트 응답 그대로: 최근 것부터 오고, 시각에는 시간대 표시가 없고, 값에는 .0이 붙는다. */
    private static final String TWO_CANDLES = """
            [{"market":"KRW-BTC","candle_date_time_utc":"2027-01-01T13:15:00","candle_date_time_kst":"2027-01-01T22:15:00",
              "opening_price":66842000.0,"high_price":66876000.0,"low_price":66826000.0,"trade_price":66831000.0,
              "timestamp":1798810115502,"candle_acc_trade_price":345076891.93554,"candle_acc_trade_volume":5.16301643,"unit":15},
             {"market":"KRW-BTC","candle_date_time_utc":"2027-01-01T13:00:00","candle_date_time_kst":"2027-01-01T22:00:00",
              "opening_price":66800000.0,"high_price":66900000.0,"low_price":66790000.0,"trade_price":66842000.0,
              "timestamp":1798809299000,"candle_acc_trade_price":545076891.1,"candle_acc_trade_volume":8.1,"unit":15}]""";

    /** 실제로 자지 않고, 차례를 기다린 시간만 적어 둔다. */
    private final AtomicLong now = new AtomicLong();
    private final List<Long> waits = new ArrayList<>();

    private MockRestServiceServer server;
    private UpbitCandleClient client;

    @BeforeEach
    void setUp() {
        client = newClient(new RequestLimiter(UpbitCandleClient.REQUEST_INTERVAL, now::get, nanos -> {
            waits.add(nanos);
            now.addAndGet(nanos);
        }));
    }

    private UpbitCandleClient newClient(RequestLimiter limiter) {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        return new UpbitCandleClient(builder.build(), limiter);
    }

    @Test
    void 분봉은_분_단위_주소로_조회하고_오래된_것부터_돌려준다() {
        server.expect(requestTo(BASE_URL + "/candles/minutes/15?market=KRW-BTC&count=2"))
                .andRespond(withSuccess(TWO_CANDLES, MediaType.APPLICATION_JSON));

        List<Candle> candles = client.fetch(Market.BTC, CandleUnit.MINUTE_15, null, 2);

        server.verify();
        assertThat(candles).hasSize(2);
        Candle older = candles.get(0);
        assertThat(older.startedAt()).isEqualTo(Instant.parse("2027-01-01T13:00:00Z"));
        assertThat(older.open().toPlainString()).isEqualTo("66800000");
        assertThat(older.high().toPlainString()).isEqualTo("66900000");
        assertThat(older.low().toPlainString()).isEqualTo("66790000");
        assertThat(older.close().toPlainString()).isEqualTo("66842000");
        assertThat(older.volume().toPlainString()).isEqualTo("8.1");
        assertThat(candles.get(1).startedAt()).isEqualTo(Instant.parse("2027-01-01T13:15:00Z"));
        assertThat(candles.get(1).volume().toPlainString()).isEqualTo("5.16301643");
    }

    @Test
    void 일봉은_일_단위_주소로_조회한다() {
        server.expect(requestTo(BASE_URL + "/candles/days?market=KRW-BTC&count=200"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(client.fetch(Market.BTC, CandleUnit.DAY, null, 200)).isEmpty();
        server.verify();
    }

    @Test
    void 주봉과_월봉은_주_단위_월_단위_주소로_조회한다() {
        server.expect(requestTo(BASE_URL + "/candles/weeks?market=KRW-BTC&count=200"))
                .andRespond(withSuccess("""
                        [{"market":"KRW-BTC","candle_date_time_utc":"2026-12-28T00:00:00","candle_date_time_kst":"2026-12-28T09:00:00",
                          "opening_price":66367000.0,"high_price":67250000.0,"low_price":63111000.0,"trade_price":63822000.0,
                          "timestamp":1798875000000,"candle_acc_trade_price":1.0,"candle_acc_trade_volume":9120.5,
                          "first_day_of_period":"2026-12-28"}]""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith(BASE_URL + "/candles/months?")))
                .andExpect(queryParam("market", "KRW-BTC"))
                .andExpect(queryParam("count", "200"))
                .andExpect(queryParam("to", "2026-12-01T00:00:00Z"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        List<Candle> weeks = client.fetch(Market.BTC, CandleUnit.WEEK, null, 200);
        List<Candle> months = client.fetch(Market.BTC, CandleUnit.MONTH, Instant.parse("2026-12-01T00:00:00Z"), 200);

        server.verify();
        assertThat(weeks).hasSize(1);
        assertThat(weeks.get(0).startedAt()).isEqualTo(Instant.parse("2026-12-28T00:00:00Z"));
        assertThat(weeks.get(0).close().toPlainString()).isEqualTo("63822000");
        assertThat(weeks.get(0).volume().toPlainString()).isEqualTo("9120.5");
        assertThat(months).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "MINUTE_1, /candles/minutes/1", "MINUTE_3, /candles/minutes/3", "MINUTE_5, /candles/minutes/5",
            "MINUTE_10, /candles/minutes/10", "MINUTE_15, /candles/minutes/15", "MINUTE_30, /candles/minutes/30",
            "MINUTE_60, /candles/minutes/60", "MINUTE_240, /candles/minutes/240",
            "DAY, /candles/days", "WEEK, /candles/weeks", "MONTH, /candles/months",
    })
    void 단위마다_업비트의_주소가_정해져_있다(CandleUnit unit, String path) {
        server.expect(requestTo(BASE_URL + path + "?market=KRW-BTC&count=200"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(client.fetch(Market.BTC, unit, null, 200)).isEmpty();
        server.verify();
    }

    @Test
    void 이전_구간은_to에_UTC_시각을_적어_조회한다() {
        server.expect(requestTo(startsWith(BASE_URL + "/candles/minutes/240?")))
                .andExpect(queryParam("market", "KRW-BTC"))
                .andExpect(queryParam("count", "200"))
                .andExpect(queryParam("to", "2026-12-30T04:00:00Z"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.fetch(Market.BTC, CandleUnit.MINUTE_240, Instant.parse("2026-12-30T04:00:00Z"), 200);

        server.verify();
    }

    @Test
    void 읽을_수_없는_캔들은_빼고_돌려준다() {
        server.expect(requestTo(startsWith(BASE_URL)))
                .andRespond(withSuccess("""
                        [{"candle_date_time_utc":"2027-01-01T13:15:00","opening_price":1,"high_price":2,"low_price":1,
                          "trade_price":2,"candle_acc_trade_volume":3},
                         {"candle_date_time_utc":"어제","opening_price":1,"high_price":2,"low_price":1,
                          "trade_price":2,"candle_acc_trade_volume":3},
                         {"candle_date_time_utc":"2027-01-01T13:00:00","opening_price":1,"high_price":2,"low_price":1}]""",
                        MediaType.APPLICATION_JSON));

        assertThat(client.fetch(Market.BTC, CandleUnit.MINUTE_15, null, 3)).hasSize(1);
    }

    @Test
    void 업비트가_한도를_넘었다고_답하면_받아오지_못한_것이다() {
        server.expect(requestTo(startsWith(BASE_URL))).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.MARKET_DATA_UNAVAILABLE);
    }

    @Test
    void 업비트_서버_오류도_받아오지_못한_것이다() {
        server.expect(requestTo(startsWith(BASE_URL))).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        assertThatThrownBy(() -> client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200))
                .isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void 요청이_몰려_차례를_얻지_못하면_업비트에_보내지_않는다() {
        // 한 시간에 한 번만 보내는 제한: 두 번째 요청은 기다려도 차례가 오지 않는다.
        client = newClient(new RequestLimiter(Duration.ofHours(1)));
        server.expect(requestTo(startsWith(BASE_URL))).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200);

        assertThatThrownBy(() -> client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.MARKET_DATA_UNAVAILABLE);
        server.verify();
    }

    @Test
    void 잇따른_조회는_0점2초씩_띄워_보낸다() {
        server.expect(ExpectedCount.times(3), requestTo(startsWith(BASE_URL)))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200);
        client.fetch(Market.BTC, CandleUnit.MINUTE_5, null, 200);
        client.fetch(Market.BTC, CandleUnit.MINUTE_15, null, 200);

        assertThat(waits).containsExactly(Duration.ofMillis(200).toNanos(), Duration.ofMillis(200).toNanos());
    }

    @Test
    void 업비트가_이번_초의_한도를_다_썼다고_알리면_1초_쉰다() {
        HttpHeaders headers = new HttpHeaders();
        headers.add(UpbitCandleClient.REMAINING_HEADER, "group=candles; min=590; sec=0");
        server.expect(ExpectedCount.once(), requestTo(startsWith(BASE_URL)))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON).headers(headers));
        server.expect(ExpectedCount.once(), requestTo(startsWith(BASE_URL)))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200);
        client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200);

        assertThat(waits).containsExactly(UpbitCandleClient.BACK_OFF.toNanos());
    }

    @Test
    void 업비트가_거절하면_1초_쉰_뒤에_다시_보낸다() {
        server.expect(ExpectedCount.once(), requestTo(startsWith(BASE_URL))).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(ExpectedCount.once(), requestTo(startsWith(BASE_URL)))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200))
                .isInstanceOf(ServiceUnavailableException.class);
        client.fetch(Market.BTC, CandleUnit.MINUTE_1, null, 200);

        assertThat(waits).containsExactly(UpbitCandleClient.BACK_OFF.toNanos());
    }

    @Test
    void 남은_요청_수_헤더를_읽는다() {
        assertThat(UpbitCandleClient.isExhausted("group=candles; min=600; sec=0")).isTrue();
        assertThat(UpbitCandleClient.isExhausted("group=candles; min=0; sec=9")).isFalse();
        assertThat(UpbitCandleClient.isExhausted("group=candles; min=600; sec=10")).isFalse();
        assertThat(UpbitCandleClient.isExhausted("group=candles; min=600")).isFalse();
        assertThat(UpbitCandleClient.isExhausted("")).isFalse();
        assertThat(UpbitCandleClient.isExhausted(null)).isFalse();
    }
}
