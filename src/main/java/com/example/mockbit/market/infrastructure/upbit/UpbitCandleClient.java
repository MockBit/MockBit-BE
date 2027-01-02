package com.example.mockbit.market.infrastructure.upbit;

import com.example.mockbit.common.exception.MockbitErrorCode;
import com.example.mockbit.common.exception.ServiceUnavailableException;
import com.example.mockbit.market.application.CandleSource;
import com.example.mockbit.market.domain.Candle;
import com.example.mockbit.market.domain.CandleUnit;
import com.example.mockbit.market.domain.Market;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 업비트 REST API에서 캔들을 가져온다.
 * <p>
 * 서버에서 보내는 캔들 조회는 초당 10회까지 허용된다(브라우저가 직접 보내면 10초에 1회). 한도를 넘기면 거절당하고,
 * 계속 넘기면 한동안 접속이 막힌다. 그래서 한도의 절반인 초당 5회 꼴로 REQUEST_INTERVAL마다 하나씩만 보낸다.
 * 차례를 MAX_WAIT 안에 얻지 못하면 업비트에 묻지 않고 받아오지 못한 것으로 답한다.
 * 업비트가 이번 초의 한도를 다 썼다고 알려 오거나(Remaining-Req의 sec=0) 거절하면(429) BACK_OFF 동안 쉰다.
 */
@Slf4j
@Component
@UpbitSource
public class UpbitCandleClient implements CandleSource {

    static final Duration REQUEST_INTERVAL = Duration.ofMillis(200);
    static final Duration MAX_WAIT = Duration.ofSeconds(2);
    static final Duration BACK_OFF = Duration.ofSeconds(1);
    /** 업비트가 남은 요청 수를 알려 주는 응답 헤더. 값의 꼴: group=candles; min=600; sec=9 */
    static final String REMAINING_HEADER = "Remaining-Req";
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    /** 업비트가 받는 to 값의 꼴. UTC 기준이다. */
    private static final DateTimeFormatter TO_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC);

    private static final Pattern REMAINING_PER_SECOND = Pattern.compile("\\bsec=(\\d{1,9})\\b");

    private final RestClient restClient;
    private final RequestLimiter limiter;

    @Autowired
    public UpbitCandleClient(@Value("${mockbit.market-data.upbit.rest-url:https://api.upbit.com/v1}") String baseUrl) {
        this(RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory()).build(),
                new RequestLimiter(REQUEST_INTERVAL));
    }

    UpbitCandleClient(RestClient restClient, RequestLimiter limiter) {
        this.restClient = restClient;
        this.limiter = limiter;
    }

    private static SimpleClientHttpRequestFactory requestFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) READ_TIMEOUT.toMillis());
        return factory;
    }

    @Override
    public List<Candle> fetch(Market market, CandleUnit unit, Instant before, int count) {
        if (!limiter.tryAcquire(MAX_WAIT)) {
            log.warn("업비트 캔들 조회가 몰려 요청을 보내지 못했습니다. - Market: {}, Unit: {}", market, unit.key());
            throw new ServiceUnavailableException(MockbitErrorCode.MARKET_DATA_UNAVAILABLE);
        }
        try {
            ResponseEntity<UpbitCandle[]> response = restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path(pathOf(unit))
                                .queryParam("market", UpbitMarketCode.of(market))
                                .queryParam("count", count);
                        if (before != null) {
                            uriBuilder.queryParam("to", TO_FORMAT.format(before));
                        }
                        return uriBuilder.build();
                    })
                    .retrieve()
                    .toEntity(UpbitCandle[].class);
            if (isExhausted(response.getHeaders().getFirst(REMAINING_HEADER))) {
                limiter.pause(BACK_OFF);
            }
            return toCandles(response.getBody());
        } catch (RestClientException e) {
            if (e instanceof HttpClientErrorException.TooManyRequests) {
                limiter.pause(BACK_OFF);
            }
            log.warn("업비트에서 캔들을 받아오지 못했습니다. - Market: {}, Unit: {}, Error: {}", market, unit.key(), e.getMessage());
            throw new ServiceUnavailableException(MockbitErrorCode.MARKET_DATA_UNAVAILABLE, e);
        }
    }

    /** 이번 초에 더 보낼 수 있는 요청이 없으면 true. 헤더가 없거나 읽을 수 없으면 false. */
    static boolean isExhausted(String remaining) {
        if (remaining == null) {
            return false;
        }
        Matcher matcher = REMAINING_PER_SECOND.matcher(remaining);
        return matcher.find() && Integer.parseInt(matcher.group(1)) == 0;
    }

    /** 업비트가 그 단위의 캔들을 내주는 주소. 분봉은 업비트가 받는 분 단위(1, 3, 5, 10, 15, 30, 60, 240)만 있다. */
    private static String pathOf(CandleUnit unit) {
        return switch (unit) {
            case MINUTE_1 -> "/candles/minutes/1";
            case MINUTE_3 -> "/candles/minutes/3";
            case MINUTE_5 -> "/candles/minutes/5";
            case MINUTE_10 -> "/candles/minutes/10";
            case MINUTE_15 -> "/candles/minutes/15";
            case MINUTE_30 -> "/candles/minutes/30";
            case MINUTE_60 -> "/candles/minutes/60";
            case MINUTE_240 -> "/candles/minutes/240";
            case DAY -> "/candles/days";
            case WEEK -> "/candles/weeks";
            case MONTH -> "/candles/months";
        };
    }

    /** 업비트는 최근 것부터 주므로 오래된 것부터로 뒤집는다. 읽을 수 없는 캔들은 뺀다. */
    private List<Candle> toCandles(UpbitCandle[] body) {
        if (body == null) {
            return List.of();
        }
        return Arrays.stream(body)
                .map(UpbitCandle::toCandle)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Candle::startedAt))
                .toList();
    }

    /**
     * 업비트 캔들 응답의 한 줄.
     *
     * @param startedAtUtc 캔들 시작 시각(UTC). 시간대 표시 없이 온다. 응답의 timestamp는 마지막 체결 시각이라 쓰지 않는다.
     * @param closingPrice 종가. 업비트는 trade_price라고 부른다.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record UpbitCandle(
            @JsonProperty("candle_date_time_utc") String startedAtUtc,
            @JsonProperty("opening_price") BigDecimal openingPrice,
            @JsonProperty("high_price") BigDecimal highPrice,
            @JsonProperty("low_price") BigDecimal lowPrice,
            @JsonProperty("trade_price") BigDecimal closingPrice,
            @JsonProperty("candle_acc_trade_volume") BigDecimal volume
    ) {

        Candle toCandle() {
            if (startedAtUtc == null || openingPrice == null || highPrice == null
                    || lowPrice == null || closingPrice == null || volume == null) {
                return null;
            }
            try {
                Instant startedAt = LocalDateTime.parse(startedAtUtc).toInstant(ZoneOffset.UTC);
                return new Candle(startedAt, plain(openingPrice), plain(highPrice), plain(lowPrice), plain(closingPrice), plain(volume));
            } catch (DateTimeParseException e) {
                return null;
            }
        }

        /** 66842000.0처럼 온 값의 뒤에 붙은 0을 떼어 낸다. */
        private static BigDecimal plain(BigDecimal value) {
            return value.stripTrailingZeros();
        }
    }
}
