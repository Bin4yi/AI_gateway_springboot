package com.agentgate.budget.dao;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class BudgetRedisDao {

    private final StringRedisTemplate redisTemplate;
    private final RedisScript<Long> reserveScript;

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

    public void commit(String tenantId, long estimatedAmount, long actualCost) {
        String k = key(tenantId);
        redisTemplate.opsForHash().increment(k, "reserved", -estimatedAmount);
        redisTemplate.opsForHash().increment(k, "used", actualCost);
    }
}