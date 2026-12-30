package com.example.mockbit.common.infrastructure.redis;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 문자열 값만 다루는 Redis 접근 계층. (RedisTemplate의 값 직렬화가 StringRedisSerializer)
 */
@Service
@RequiredArgsConstructor
public class RedisService {

    private final RedisTemplate<String, Object> redisTemplate;

    public Long setGeneratedValue(String key) {
        return redisTemplate.opsForValue().increment(key, 1);
    }

    public void saveData(String key, String value) {
        redisTemplate.opsForValue().set(key, value);
    }

    public String getData(String key) {
        return Objects.toString(redisTemplate.opsForValue().get(key), null);
    }

    public void saveListData(String key, String value) {
        redisTemplate.opsForList().leftPush(key, value);
    }

    public List<String> getListData(String key) {
        List<Object> values = redisTemplate.opsForList().range(key, 0, -1);
        if (values == null) {
            return List.of();
        }
        return values.stream().map(Object::toString).toList();
    }

    public void removeListData(String key, String value) {
        redisTemplate.opsForList().remove(key, 1, value);
    }

    /**
     * @return 이 호출로 키가 실제로 지워졌으면 true
     */
    public boolean deleteData(String key) {
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    public Set<String> getKeys(String pattern) {
        Set<String> keys = redisTemplate.keys(pattern);
        return keys == null ? Set.of() : keys;
    }
}
