package com.example.mockbit.market.application;

import com.example.mockbit.common.exception.MockBitException;
import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.market.application.response.CandlesAppResponse;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 차트에 그릴 캔들을 내준다.
 * <p>
 * 캔들은 시세 공급처에서 가져오는데, 공급처가 받아 주는 요청 수에는 한도가 있다. 그래서 같은 조회는 잠깐 기억해 두고 함께 쓴다.
 * <ul>
 *   <li>아직 끝나지 않은 캔들이 들어 있는 조회(가장 최근 구간)는 LIVE_TTL 동안만 기억한다.
 *       여러 사람이 같은 차트를 동시에 열어도 공급처에는 한 번만 묻는다.</li>
 *   <li>이미 끝난 캔들만 들어 있는 조회(차트를 왼쪽으로 넘길 때)는 값이 바뀌지 않으므로 CLOSED_TTL 동안 기억한다.</li>
 *   <li>같은 조회가 동시에 들어오면 먼저 온 요청이 받아 올 때까지 기다렸다가 그 결과를 함께 쓴다.</li>
 *   <li>받아오지 못한 조회도 FAILURE_TTL 동안은 다시 묻지 않는다. 공급처가 막혔을 때 요청을 더 쌓지 않기 위해서다.</li>
 * </ul>
 * 되도록 많은 요청이 같은 조회를 나눠 쓰도록, 공급처에는 늘 MAX_COUNT개를 묻고(적게 달라는 요청에는 잘라서 준다)
 * before는 캔들의 경계로 맞춘다. 그래서 기억하는 조회는 종목·단위·구간으로만 갈린다.
 */
@Service
@RequiredArgsConstructor
public class CandleService {

    public static final int DEFAULT_COUNT = 200;
    public static final int MAX_COUNT = 200;

    static final Duration LIVE_TTL = Duration.ofSeconds(1);
    static final Duration CLOSED_TTL = Duration.ofMinutes(10);
    static final Duration FAILURE_TTL = Duration.ofSeconds(1);
    /** 캔들이 끝난 뒤 이만큼 지나야 값이 더 바뀌지 않는 것으로 본다. */
    static final Duration SETTLE_DELAY = Duration.ofSeconds(10);
    static final int MAX_CACHED_PAGES = 300;
    /** before로 받는 가장 큰 값(9999-12-31). 그보다 크면 시각으로 볼 수 없다. */
    static final long MAX_BEFORE_MILLIS = 253_402_300_799_999L;

    private final CandleSource candleSource;
    private final Clock clock;
    private final ConcurrentHashMap<PageKey, Page> pages = new ConcurrentHashMap<>();

    /**
     * @param symbol 종목 기호
     * @param unit   캔들 단위(분). 일봉은 1440
     * @param before 캔들 시작 시각(ms). 이보다 앞에서 시작한 캔들만 준다. 없으면 가장 최근 캔들부터다.
     * @param count  가져올 개수. 없으면 DEFAULT_COUNT, MAX_COUNT보다 크면 MAX_COUNT
     * @throws MockBitException 종목을 모르면 UNSUPPORTED_MARKET, 나머지 조건이 틀리면 INVALID_CANDLE_REQUEST
     * @throws com.example.mockbit.common.exception.ServiceUnavailableException 공급처에서 받아오지 못했을 때
     */
    public CandlesAppResponse getCandles(String symbol, String unit, String before, String count) {
        Market market = Market.from(symbol);
        CandleUnit candleUnit = CandleUnit.ofKey(unit);
        int size = parseCount(count);
        Instant now = clock.instant();
        Instant beforeTime = parseBefore(before, candleUnit, now);

        List<Candle> page = load(new PageKey(market, candleUnit, beforeTime), now);
        List<Candle> candles = page.size() > size ? page.subList(page.size() - size, page.size()) : page;
        boolean hasMore = page.size() > size || page.size() >= MAX_COUNT;
        return CandlesAppResponse.of(market, candleUnit, candles, hasMore);
    }

    private int parseCount(String count) {
        if (count == null || count.isBlank()) {
            return DEFAULT_COUNT;
        }
        try {
            int parsed = Integer.parseInt(count.trim());
            if (parsed < 1) {
                throw new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST);
            }
            return Math.min(parsed, MAX_COUNT);
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        }
    }

    /**
     * before를 캔들의 경계로 맞춘다. 캔들 중간의 시각이면 그 캔들도 '앞에서 시작한 캔들'이므로 다음 캔들의 시작으로 올린다.
     * 그 경계가 지금보다 뒤면 '가장 최근부터'와 같은 조회이므로 null이다.
     */
    private Instant parseBefore(String before, CandleUnit unit, Instant now) {
        if (before == null || before.isBlank()) {
            return null;
        }
        long millis;
        try {
            millis = Long.parseLong(before.trim());
        } catch (NumberFormatException e) {
            throw new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        }
        if (millis < 1 || millis > MAX_BEFORE_MILLIS) {
            throw new MockBitException(MockbitErrorCode.INVALID_CANDLE_REQUEST);
        }
        Instant time = Instant.ofEpochMilli(millis);
        Instant start = unit.startOf(time);
        Instant boundary = start.equals(time) ? time : start.plus(unit.duration());
        return boundary.isAfter(now) ? null : boundary;
    }

    private List<Candle> load(PageKey key, Instant now) {
        Page page = pages.compute(key, (k, cached) ->
                cached != null && cached.isUsable(now) ? cached : new Page(now, ttlOf(key, now)));
        if (pages.size() > MAX_CACHED_PAGES) {
            evict(now);
        }
        return page.get(() -> candleSource.fetch(key.market(), key.unit(), key.before(), MAX_COUNT), clock);
    }

    /** before가 이미 끝나서 값이 굳은 캔들의 시작 시각 이하이면, 그 앞의 캔들은 모두 끝난 캔들이다. */
    private Duration ttlOf(PageKey key, Instant now) {
        if (key.before() == null) {
            return LIVE_TTL;
        }
        Instant settledStart = key.unit().startOf(now.minus(SETTLE_DELAY));
        return key.before().isAfter(settledStart) ? LIVE_TTL : CLOSED_TTL;
    }

    /** 기한이 지난 것부터 버리고, 그래도 많으면 오래전에 만든 것부터 버린다. */
    private synchronized void evict(Instant now) {
        pages.values().removeIf(page -> !page.isUsable(now));
        int excess = pages.size() - MAX_CACHED_PAGES;
        if (excess <= 0) {
            return;
        }
        pages.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getValue().createdAt))
                .limit(excess)
                .map(java.util.Map.Entry::getKey)
                .toList()
                .forEach(pages::remove);
    }

    private record PageKey(Market market, CandleUnit unit, Instant before) {
    }

    /** 한 조회의 결과(오래된 것부터 MAX_COUNT개까지). 처음 찾는 요청이 공급처에서 받아 오고, 그동안 같은 조회를 한 요청들은 기다렸다가 함께 쓴다. */
    private static final class Page {

        private final Instant createdAt;
        private final Duration ttl;
        /** 받아 오는 중에는 기한이 없다. 받아 온 뒤(또는 실패한 뒤)부터 센다. */
        private volatile Instant expiresAt = Instant.MAX;
        private List<Candle> candles;
        private RuntimeException failure;

        private Page(Instant createdAt, Duration ttl) {
            this.createdAt = createdAt;
            this.ttl = ttl;
        }

        private boolean isUsable(Instant now) {
            return now.isBefore(expiresAt);
        }

        private synchronized List<Candle> get(Supplier<List<Candle>> loader, Clock clock) {
            if (failure != null) {
                throw failure;
            }
            if (candles == null) {
                try {
                    candles = List.copyOf(loader.get());
                    expiresAt = clock.instant().plus(ttl);
                } catch (RuntimeException e) {
                    failure = e;
                    expiresAt = clock.instant().plus(FAILURE_TTL);
                    throw e;
                }
            }
            return candles;
        }
    }
}
