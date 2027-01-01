package com.example.mockbit.common.auth;

import com.example.mockbit.common.auth.infrastructure.RedisLoginSessionStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis의 정렬 집합을 메모리의 지도로 흉내 내어, 저장소가 만료·한도·삭제를 약속대로 다루는지 확인한다.
 */
class RedisLoginSessionStoreTest {

    private static final Long USER_ID = 7L;
    private static final String KEY = "login-sessions:7";
    private static final Duration LIFETIME = Duration.ofDays(7);

    /** 키 → (세션 번호 → 만료 시각) */
    private final Map<String, Map<String, Double>> sortedSets = new HashMap<>();
    private final AtomicLong now = new AtomicLong(1_000_000L);

    private StringRedisTemplate redisTemplate;
    private RedisLoginSessionStore store;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ZSetOperations<String, String> zSet = mock(ZSetOperations.class);
        when(redisTemplate.opsForZSet()).thenReturn(zSet);
        when(redisTemplate.delete(anyString()))
                .thenAnswer(invocation -> sortedSets.remove(invocation.<String>getArgument(0)) != null);

        when(zSet.add(anyString(), anyString(), anyDouble())).thenAnswer(invocation ->
                members(invocation.getArgument(0)).put(invocation.getArgument(1), invocation.getArgument(2)) == null);
        when(zSet.removeRangeByScore(anyString(), anyDouble(), anyDouble())).thenAnswer(invocation -> {
            double min = invocation.getArgument(1);
            double max = invocation.getArgument(2);
            Map<String, Double> members = members(invocation.getArgument(0));
            int before = members.size();
            members.values().removeIf(score -> score >= min && score <= max);
            return (long) (before - members.size());
        });
        when(zSet.zCard(anyString())).thenAnswer(invocation -> (long) members(invocation.getArgument(0)).size());
        when(zSet.range(anyString(), anyLong(), anyLong())).thenAnswer(invocation -> {
            List<String> ordered = members(invocation.getArgument(0)).entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().thenComparing(Map.Entry.comparingByKey(Comparator.naturalOrder())))
                    .map(Map.Entry::getKey)
                    .toList();
            long start = invocation.getArgument(1);
            long end = invocation.getArgument(2);
            long last = end < 0 ? ordered.size() + end : Math.min(end, ordered.size() - 1L);
            Set<String> range = new LinkedHashSet<>();
            for (long index = Math.max(start, 0); index <= last; index++) {
                range.add(ordered.get((int) index));
            }
            return range;
        });
        when(zSet.remove(anyString(), any(Object[].class))).thenAnswer(invocation -> {
            Map<String, Double> members = members(invocation.getArgument(0));
            long removed = 0;
            for (Object member : (Object[]) invocation.getRawArguments()[1]) {
                if (members.remove(member) != null) {
                    removed++;
                }
            }
            return removed;
        });
        // 점수 하나를 읽는 쪽을 고르려고 Object로 좁힌다. 그러지 않으면 여러 개를 읽는 가변 인자 쪽이 잡힌다.
        when(zSet.score(anyString(), (Object) any()))
                .thenAnswer(invocation -> members(invocation.getArgument(0)).get(invocation.<Object>getArgument(1)));

        Clock clock = mock(Clock.class);
        when(clock.millis()).thenAnswer(invocation -> now.get());
        store = new RedisLoginSessionStore(redisTemplate, clock);
    }

    private Map<String, Double> members(String key) {
        return sortedSets.computeIfAbsent(key, k -> new HashMap<>());
    }

    private void afterMillis(long millis) {
        now.addAndGet(millis);
    }

    @Test
    void 저장한_세션은_살아_있고_저장하지_않은_세션과_다른_사용자의_세션은_아니다() {
        assertThat(store.save(USER_ID, "phone", LIFETIME)).isEmpty();

        assertThat(store.exists(USER_ID, "phone")).isTrue();
        assertThat(store.exists(USER_ID, "laptop")).isFalse();
        assertThat(store.exists(8L, "phone")).isFalse();
    }

    @Test
    void 사용자마다_키_하나에_만료_시각을_점수로_적고_키도_같은_기간_뒤에_사라지게_한다() {
        store.save(USER_ID, "phone", LIFETIME);

        assertThat(sortedSets).containsOnlyKeys(KEY);
        assertThat(sortedSets.get(KEY)).containsEntry("phone", (double) (now.get() + LIFETIME.toMillis()));
        verify(redisTemplate).expire(KEY, LIFETIME);
    }

    @Test
    void 기억하는_기간이_지난_세션은_살아_있지_않다() {
        store.save(USER_ID, "phone", LIFETIME);

        afterMillis(LIFETIME.toMillis() - 1);
        assertThat(store.exists(USER_ID, "phone")).isTrue();

        afterMillis(1);
        assertThat(store.exists(USER_ID, "phone")).isFalse();
    }

    @Test
    void 열_기기까지는_함께_로그인해_둘_수_있다() {
        for (int device = 1; device <= RedisLoginSessionStore.MAX_SESSIONS_PER_USER; device++) {
            assertThat(store.save(USER_ID, "device-" + device, LIFETIME)).isEmpty();
            afterMillis(1_000);
        }

        for (int device = 1; device <= RedisLoginSessionStore.MAX_SESSIONS_PER_USER; device++) {
            assertThat(store.exists(USER_ID, "device-" + device)).isTrue();
        }
        assertThat(RedisLoginSessionStore.MAX_SESSIONS_PER_USER).isEqualTo(10);
    }

    @Test
    void 열한_번째로_로그인하면_가장_오래된_로그인이_밀려나고_그_번호를_돌려준다() {
        for (int device = 1; device <= 10; device++) {
            store.save(USER_ID, "device-" + device, LIFETIME);
            afterMillis(1_000);
        }

        Set<String> evicted = store.save(USER_ID, "device-11", LIFETIME);

        assertThat(evicted).containsExactly("device-1");
        assertThat(store.exists(USER_ID, "device-1")).isFalse();
        for (int device = 2; device <= 11; device++) {
            assertThat(store.exists(USER_ID, "device-" + device)).isTrue();
        }

        afterMillis(1_000);
        assertThat(store.save(USER_ID, "device-12", LIFETIME)).containsExactly("device-2");
    }

    @Test
    void 기간이_지난_세션은_한도에_세지_않고_치운다() {
        for (int device = 1; device <= 10; device++) {
            store.save(USER_ID, "old-" + device, LIFETIME);
        }
        afterMillis(LIFETIME.toMillis());

        Set<String> evicted = store.save(USER_ID, "fresh", LIFETIME);

        assertThat(evicted).isEmpty();
        assertThat(sortedSets.get(KEY)).containsOnlyKeys("fresh");
    }

    @Test
    void 세션_하나를_지우면_지웠는지_알려_주고_다른_세션은_그대로다() {
        store.save(USER_ID, "phone", LIFETIME);
        store.save(USER_ID, "laptop", LIFETIME);

        assertThat(store.remove(USER_ID, "phone")).isTrue();
        assertThat(store.remove(USER_ID, "phone")).isFalse();
        assertThat(store.remove(8L, "laptop")).isFalse();

        assertThat(store.exists(USER_ID, "phone")).isFalse();
        assertThat(store.exists(USER_ID, "laptop")).isTrue();
    }

    @Test
    void 하나만_남기고_지우면_지워진_번호들을_돌려주고_남긴_세션은_살아_있다() {
        store.save(USER_ID, "phone", LIFETIME);
        store.save(USER_ID, "laptop", LIFETIME);
        store.save(USER_ID, "current", LIFETIME);
        store.save(8L, "someone-else", LIFETIME);

        Set<String> removed = store.removeAllExcept(USER_ID, "current");

        assertThat(removed).containsExactlyInAnyOrder("phone", "laptop");
        assertThat(store.exists(USER_ID, "current")).isTrue();
        assertThat(store.exists(USER_ID, "phone")).isFalse();
        assertThat(store.exists(USER_ID, "laptop")).isFalse();
        assertThat(store.exists(8L, "someone-else")).isTrue();
    }

    @Test
    void 남길_세션밖에_없으면_아무것도_지우지_않는다() {
        store.save(USER_ID, "current", LIFETIME);

        assertThat(store.removeAllExcept(USER_ID, "current")).isEmpty();
        assertThat(store.exists(USER_ID, "current")).isTrue();
    }

    @Test
    void 남길_세션을_주지_않으면_모두_지운다() {
        store.save(USER_ID, "phone", LIFETIME);
        store.save(USER_ID, "laptop", LIFETIME);

        assertThat(store.removeAllExcept(USER_ID, null)).containsExactlyInAnyOrder("phone", "laptop");
        assertThat(sortedSets).doesNotContainKey(KEY);
    }

    @Test
    void 모두_지우면_지워진_번호들을_돌려주고_다른_사용자의_세션은_그대로다() {
        store.save(USER_ID, "phone", LIFETIME);
        store.save(USER_ID, "laptop", LIFETIME);
        store.save(8L, "someone-else", LIFETIME);

        assertThat(store.removeAll(USER_ID)).containsExactlyInAnyOrder("phone", "laptop");

        assertThat(store.exists(USER_ID, "phone")).isFalse();
        assertThat(store.exists(USER_ID, "laptop")).isFalse();
        assertThat(store.exists(8L, "someone-else")).isTrue();
        assertThat(store.removeAll(USER_ID)).isEmpty();
    }
}
