package com.agentgate.budget.dao;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class BudgetRedisDao {

    private final StringRedisTemplate redisTemplate;
    private final RedisScript<Long> reserveScript;

    private static final DefaultRedisScript<Long> COMMIT_SCRIPT = new DefaultRedisScript<>(
            "redis.call('HINCRBY', KEYS[1], 'reserved', -tonumber(ARGV[1])); " +
                    "redis.call('HINCRBY', KEYS[1], 'used', tonumber(ARGV[2])); " +
                    "return 1;",
            Long.class
    );

    public BudgetRedisDao(StringRedisTemplate redisTemplate, RedisScript<Long> reserveScript) {
        this.redisTemplate = redisTemplate;
        this.reserveScript = reserveScript;
    }

    public boolean reserve(String tenantId, long amount) {
        Long result = redisTemplate.execute(
                reserveScript,
                List.of(key(tenantId)),
                String.valueOf(amount)
        );
        return Long.valueOf(1L).equals(result);
    }

    public void release(String tenantId, long amount) {
        redisTemplate.opsForHash().increment(key(tenantId), "reserved", -amount);
    }

    public void init(String tenantId, long limit, long used, long reserved) {
        redisTemplate.opsForHash().putAll(key(tenantId), Map.of(
                "limit", String.valueOf(limit),
                "used", String.valueOf(used),
                "reserved", String.valueOf(reserved)
        ));
    }

    public Map<Object, Object> read(String tenantId) {
        return redisTemplate.opsForHash().entries(key(tenantId));
    }

    private String key(String tenantId) {
        return "budget:" + tenantId;
    }

    public void commit(String tenantId, long estimated, long actual) {
        redisTemplate.execute(
                COMMIT_SCRIPT,
                List.of("budget:" + tenantId),
                String.valueOf(estimated),
                String.valueOf(actual)
        );
    }
}