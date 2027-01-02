package com.example.mockbit.market;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.exception.ServiceUnavailableException;
import com.example.mockbit.market.application.CandleService;
import com.example.mockbit.market.application.CandleSource;
import com.example.mockbit.market.application.response.CandlesAppResponse;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import com.example.mockbit.support.MutableClock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CandleServiceTest {

    /** 15분봉 13:15 캔들이 진행 중인 시각 */
    private static final Instant NOW = Instant.parse("2027-01-01T13:27:52Z");

    private final MutableClock clock = new MutableClock(NOW);
    private final FakeSource source = new FakeSource();
    private final CandleService service = new CandleService(source, clock);

    /** 공급처 대신 쓰는 가짜. 받은 요청을 적어 두고, 요청한 개수만큼(또는 정해 둔 개수만큼) 캔들을 돌려준다. */
    private static class FakeSource implements CandleSource {
        final List<Request> requests = new ArrayList<>();
        Integer available;
        RuntimeException failure;
        CountDownLatch hold;

        record Request(Market market, CandleUnit unit, Instant before, int count) {
        }

        @Override
        public List<Candle> fetch(Market market, CandleUnit unit, Instant before, int count) {
            synchronized (requests) {
                requests.add(new Request(market, unit, before, count));
            }
            if (hold != null) {
                try {
                    hold.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failure != null) {
                throw failure;
            }
            int size = available == null ? count : Math.min(available, count);
            // before(없으면 진행 중인 캔들의 다음 캔들)보다 앞에서 시작한 캔들을 size개, 오래된 것부터 만든다.
            LinkedList<Candle> candles = new LinkedList<>();
            Instant start = before == null ? unit.startOfNext(NOW) : before;
            for (int i = 0; i < size; i++) {
                start = unit.startOf(start.minusMillis(1));
                candles.addFirst(candle(start));
            }
            return candles;
        }

        private Candle candle(Instant startedAt) {
            return new Candle(startedAt, new BigDecimal("66842000"), new BigDecimal("66876000"),
                    new BigDecimal("66826000"), new BigDecimal("66831000"), new BigDecimal("5.16301643"));
        }
    }

    private static String millis(String instant) {
        return String.valueOf(Instant.parse(instant).toEpochMilli());
    }

    @Test
    void 캔들을_오래된_것부터_돌려준다() {
        CandlesAppResponse response = service.getCandles("BTC", "15", null, "3");

        assertThat(response.symbol()).isEqualTo("BTC");
        assertThat(response.unit()).isEqualTo("15");
        assertThat(response.candles()).extracting(CandlesAppResponse.Item::timestamp).containsExactly(
                Instant.parse("2027-01-01T12:45:00Z").toEpochMilli(),
                Instant.parse("2027-01-01T13:00:00Z").toEpochMilli(),
                Instant.parse("2027-01-01T13:15:00Z").toEpochMilli());
        CandlesAppResponse.Item last = response.candles().get(2);
        assertThat(last.open()).isEqualByComparingTo("66842000");
        assertThat(last.high()).isEqualByComparingTo("66876000");
        assertThat(last.low()).isEqualByComparingTo("66826000");
        assertThat(last.close()).isEqualByComparingTo("66831000");
        assertThat(last.volume()).isEqualByComparingTo("5.16301643");
    }

    @Test
    void 개수를_적지_않으면_200개를_조회한다() {
        service.getCandles("BTC", "15", null, null);
        service.getCandles("btc", "1440", null, " ");

        assertThat(source.requests).extracting(FakeSource.Request::count).containsExactly(200, 200);
        assertThat(source.requests.get(0).before()).isNull();
        assertThat(source.requests.get(1).unit()).isEqualTo(CandleUnit.DAY);
    }

    @Test
    void 개수는_200개까지만_준다() {
        CandlesAppResponse response = service.getCandles("BTC", "15", null, "5000");

        assertThat(source.requests.get(0).count()).isEqualTo(200);
        assertThat(response.candles()).hasSize(200);
    }

    @Test
    void 적게_달라고_해도_공급처에는_200개를_묻고_가장_최근_것부터_잘라_준다() {
        CandlesAppResponse response = service.getCandles("BTC", "15", null, "2");

        assertThat(source.requests.get(0).count()).isEqualTo(200);
        assertThat(response.candles()).extracting(CandlesAppResponse.Item::timestamp).containsExactly(
                Instant.parse("2027-01-01T13:00:00Z").toEpochMilli(),
                Instant.parse("2027-01-01T13:15:00Z").toEpochMilli());
        assertThat(response.hasMore()).isTrue();
    }

    @Test
    void 개수만_다른_조회는_한_번_받아_온_것을_나눠_쓴다() {
        service.getCandles("BTC", "15", null, null);
        service.getCandles("BTC", "15", null, "100");
        service.getCandles("BTC", "15", null, "1");

        assertThat(source.requests).hasSize(1);
    }

    @Test
    void 준_것보다_앞의_캔들이_남아_있을_수_있으면_hasMore다() {
        assertThat(service.getCandles("BTC", "15", null, "50").hasMore()).isTrue();
        assertThat(service.getCandles("BTC", "15", null, "200").hasMore()).isTrue();

        // 공급처에 49개뿐이면: 49개를 다 주면 더 없고, 그중 10개만 주면 더 있다.
        source.available = 49;
        assertThat(service.getCandles("BTC", "5", null, "50").hasMore()).isFalse();
        assertThat(service.getCandles("BTC", "5", null, "50").candles()).hasSize(49);
        assertThat(service.getCandles("BTC", "5", null, "49").hasMore()).isFalse();
        assertThat(service.getCandles("BTC", "5", null, "10").hasMore()).isTrue();
        assertThat(service.getCandles("BTC", "5", null, "10").candles()).hasSize(10);
    }

    @Test
    void before를_주면_그_시각보다_앞의_캔들을_조회한다() {
        service.getCandles("BTC", "15", millis("2027-01-01T10:00:00Z"), "2");

        assertThat(source.requests.get(0).before()).isEqualTo(Instant.parse("2027-01-01T10:00:00Z"));
    }

    @Test
    void 지금보다_뒤의_before는_가장_최근부터_조회하는_것과_같다() {
        service.getCandles("BTC", "15", millis("2027-01-02T00:00:00Z"), "2");
        service.getCandles("BTC", "15", null, "2");

        assertThat(source.requests).hasSize(1);
        assertThat(source.requests.get(0).before()).isNull();
    }

    @Test
    void 캔들_중간의_before는_그_캔들까지_들어가도록_다음_캔들의_시작으로_맞춘다() {
        // 10:07보다 앞에서 시작한 15분봉에는 10:00 캔들이 들어간다. 10:15보다 앞에서 시작한 캔들과 같다.
        service.getCandles("BTC", "15", millis("2027-01-01T10:07:31Z"), null);
        service.getCandles("BTC", "15", millis("2027-01-01T10:15:00Z"), null);
        service.getCandles("BTC", "15", millis("2027-01-01T10:00:01Z"), null);

        assertThat(source.requests).hasSize(1);
        assertThat(source.requests.get(0).before()).isEqualTo(Instant.parse("2027-01-01T10:15:00Z"));
    }

    @Test
    void 주봉과_월봉도_오래된_것부터_돌려준다() {
        // 지금은 2027-01-01(금) 13:27:52. 진행 중인 주봉은 12-28(월), 월봉은 01-01에 시작했다.
        CandlesAppResponse weeks = service.getCandles("BTC", "week", null, "3");
        CandlesAppResponse months = service.getCandles("BTC", "month", null, "3");

        assertThat(weeks.unit()).isEqualTo("week");
        assertThat(weeks.candles()).extracting(CandlesAppResponse.Item::timestamp).containsExactly(
                Instant.parse("2026-12-14T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-12-21T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-12-28T00:00:00Z").toEpochMilli());
        assertThat(months.unit()).isEqualTo("month");
        assertThat(months.candles()).extracting(CandlesAppResponse.Item::timestamp).containsExactly(
                Instant.parse("2026-11-01T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-12-01T00:00:00Z").toEpochMilli(),
                Instant.parse("2027-01-01T00:00:00Z").toEpochMilli());
        assertThat(source.requests).extracting(FakeSource.Request::unit)
                .containsExactly(CandleUnit.WEEK, CandleUnit.MONTH);
    }

    @Test
    void 주_중간의_before는_다음_월요일로_맞춘다() {
        // 12-16(수)보다 앞에서 시작한 주봉에는 12-14(월) 캔들이 들어간다. 12-21(월)보다 앞에서 시작한 캔들과 같다.
        service.getCandles("BTC", "week", millis("2026-12-16T05:00:00Z"), null);
        service.getCandles("BTC", "week", millis("2026-12-21T00:00:00Z"), null);
        service.getCandles("BTC", "week", millis("2026-12-20T23:59:59Z"), null);

        assertThat(source.requests).hasSize(1);
        assertThat(source.requests.get(0).before()).isEqualTo(Instant.parse("2026-12-21T00:00:00Z"));
    }

    @Test
    void 달_중간의_before는_다음_달_1일로_맞춘다() {
        // 2월은 다른 달보다 짧아도 3월 1일로 맞춰진다.
        service.getCandles("BTC", "month", millis("2026-02-10T00:00:00Z"), null);
        service.getCandles("BTC", "month", millis("2026-03-01T00:00:00Z"), null);
        service.getCandles("BTC", "month", millis("2026-02-28T23:59:59Z"), null);

        assertThat(source.requests).hasSize(1);
        assertThat(source.requests.get(0).before()).isEqualTo(Instant.parse("2026-03-01T00:00:00Z"));
    }

    @Test
    void 진행_중인_주나_달_안의_before는_가장_최근부터_조회하는_것과_같다() {
        service.getCandles("BTC", "week", millis("2026-12-30T00:00:00Z"), null);
        service.getCandles("BTC", "week", null, null);
        service.getCandles("BTC", "month", millis("2027-01-01T00:00:01Z"), null);
        service.getCandles("BTC", "month", null, null);

        assertThat(source.requests).hasSize(2);
        assertThat(source.requests).extracting(FakeSource.Request::before).containsOnlyNulls();
    }

    @Test
    void 진행_중인_캔들_안의_before는_가장_최근부터_조회하는_것과_같다() {
        // 지금은 13:27:52. 13:20보다 앞에서 시작한 15분봉은 진행 중인 13:15 캔들까지다.
        service.getCandles("BTC", "15", millis("2027-01-01T13:20:00Z"), null);
        service.getCandles("BTC", "15", null, null);

        assertThat(source.requests).hasSize(1);
        assertThat(source.requests.get(0).before()).isNull();
    }

    @Test
    void 모르는_종목은_조회할_수_없다() {
        assertThatThrownBy(() -> service.getCandles("NOPE", "15", null, null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.UNSUPPORTED_MARKET);
        assertThat(source.requests).isEmpty();
    }

    @Test
    void 단위가_없거나_틀리면_조회할_수_없다() {
        assertThatThrownBy(() -> service.getCandles("BTC", null, null, null))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        assertThatThrownBy(() -> service.getCandles("BTC", "7", null, null))
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        assertThat(source.requests).isEmpty();
    }

    @Test
    void 시각으로_볼_수_없는_before는_조회할_수_없다() {
        assertThatThrownBy(() -> service.getCandles("BTC", "15", String.valueOf(Long.MAX_VALUE), null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        assertThat(source.requests).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5", "99999999999999999999"})
    void 개수나_before가_틀리면_조회할_수_없다(String wrong) {
        assertThatThrownBy(() -> service.getCandles("BTC", "15", null, wrong))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        assertThatThrownBy(() -> service.getCandles("BTC", "15", wrong, null))
                .isInstanceOf(MockBitException.class)
                .extracting("errorCode").isEqualTo(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        assertThat(source.requests).isEmpty();
    }

    @Test
    void 같은_최근_조회는_1초_동안_공급처에_한_번만_묻는다() {
        service.getCandles("BTC", "15", null, null);
        clock.advance(Duration.ofMillis(900));
        service.getCandles("BTC", "15", null, null);

        assertThat(source.requests).hasSize(1);

        clock.advance(Duration.ofMillis(200));
        service.getCandles("BTC", "15", null, null);

        assertThat(source.requests).hasSize(2);
    }

    @Test
    void 단위나_구간이_다르면_따로_묻는다() {
        service.getCandles("BTC", "15", null, null);
        service.getCandles("BTC", "5", null, null);
        service.getCandles("BTC", "15", millis("2027-01-01T10:00:00Z"), null);
        service.getCandles("BTC", "15", millis("2027-01-01T10:15:00Z"), null);

        assertThat(source.requests).hasSize(4);
    }

    @Test
    void 이미_끝난_캔들만_있는_조회는_10분_동안_다시_묻지_않는다() {
        String before = millis("2027-01-01T13:15:00Z");
        service.getCandles("BTC", "15", before, null);
        clock.advance(Duration.ofMinutes(9));
        service.getCandles("BTC", "15", before, null);

        assertThat(source.requests).hasSize(1);

        clock.advance(Duration.ofMinutes(2));
        service.getCandles("BTC", "15", before, null);

        assertThat(source.requests).hasSize(2);
    }

    @Test
    void 방금_끝난_캔들은_값이_굳을_때까지_오래_기억하지_않는다() {
        // 13:30:05 — 13:15 캔들이 끝난 지 5초. 13:30보다 앞의 캔들을 물으면 그 캔들이 들어간다.
        clock.advance(Duration.between(NOW, Instant.parse("2027-01-01T13:30:05Z")));
        String before = millis("2027-01-01T13:30:00Z");
        service.getCandles("BTC", "15", before, null);
        clock.advance(Duration.ofSeconds(2));
        service.getCandles("BTC", "15", before, null);

        assertThat(source.requests).hasSize(2);

        // 13:30:20이 지나면 굳은 것으로 보고 오래 기억한다.
        clock.advance(Duration.ofSeconds(15));
        service.getCandles("BTC", "15", before, null);
        clock.advance(Duration.ofMinutes(5));
        service.getCandles("BTC", "15", before, null);

        assertThat(source.requests).hasSize(3);
    }

    @Test
    void 받아오지_못한_조회는_1초_동안_다시_묻지_않고_그_뒤에_다시_묻는다() {
        source.failure = new ServiceUnavailableException(MockbitErrorCode.MARKET_DATA_UNAVAILABLE);

        assertThatThrownBy(() -> service.getCandles("BTC", "15", null, null))
                .isInstanceOf(ServiceUnavailableException.class);
        clock.advance(Duration.ofMillis(500));
        assertThatThrownBy(() -> service.getCandles("BTC", "15", null, null))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(source.requests).hasSize(1);

        source.failure = null;
        clock.advance(Duration.ofMillis(600));

        assertThat(service.getCandles("BTC", "15", null, null).candles()).hasSize(200);
        assertThat(source.requests).hasSize(2);
    }

    @Test
    void 같은_조회가_동시에_들어오면_공급처에는_한_번만_묻고_결과를_함께_쓴다() throws Exception {
        source.hold = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Future<CandlesAppResponse>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(() -> service.getCandles("BTC", "15", null, null)));
            }
            // 모두가 같은 조회에 매달릴 시간을 준 뒤 공급처의 응답을 풀어 준다.
            Thread.sleep(200);
            source.hold.countDown();

            for (Future<CandlesAppResponse> result : results) {
                assertThat(result.get(5, TimeUnit.SECONDS).candles()).hasSize(200);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(source.requests).hasSize(1);
    }

    @Test
    void 기억해_둔_조회가_너무_많아지면_오래된_것부터_버린다() {
        Instant base = Instant.parse("2026-06-01T00:00:00Z");
        for (int i = 0; i <= 300; i++) {
            clock.advance(Duration.ofMillis(1));
            service.getCandles("BTC", "15", String.valueOf(base.plus(Duration.ofMinutes(15L * i)).toEpochMilli()), "1");
        }
        assertThat(source.requests).hasSize(301);

        // 가장 나중에 넣은 조회는 남아 있고, 가장 먼저 넣은 조회는 버려져 다시 묻는다.
        service.getCandles("BTC", "15", String.valueOf(base.plus(Duration.ofMinutes(15L * 300)).toEpochMilli()), "1");
        assertThat(source.requests).hasSize(301);

        service.getCandles("BTC", "15", String.valueOf(base.toEpochMilli()), "1");
        assertThat(source.requests).hasSize(302);
    }
}
