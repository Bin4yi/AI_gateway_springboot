package com.agentgate.common.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;

@Aspect
@Component
public class IdempotencyAspect {

    private static final String HEADER_NAME = "Idempotency-Key";
    private static final String IN_PROGRESS = "IN_PROGRESS";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public IdempotencyAspect(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Around("@annotation(idempotent)")
    public Object handleIdempotency(ProceedingJoinPoint pjp, Idempotent idempotent) throws Throwable {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
        String key = attrs.getRequest().getHeader(HEADER_NAME);
        if (key == null || key.isBlank()) {
            throw new MissingIdempotencyKeyException("Missing Idempotency-Key header");
        }

        String redisKey = "idem:" + key;
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(redisKey, IN_PROGRESS, Duration.ofSeconds(idempotent.lockSeconds()));

        if (!Boolean.TRUE.equals(acquired)) {
            String saved = redisTemplate.opsForValue().get(redisKey);
            if (saved == null || IN_PROGRESS.equals(saved)) {
                throw new IdempotencyConflictException("Request with this Idempotency-Key is already in progress");
            }
            Class<?> returnType = ((MethodSignature) pjp.getSignature()).getReturnType();
            return objectMapper.readValue(saved, returnType);
        }

        try {
            Object result = pjp.proceed();
            String json = objectMapper.writeValueAsString(result);
            redisTemplate.opsForValue().set(redisKey, json, Duration.ofSeconds(idempotent.ttlSeconds()));
            return result;
        } catch (Throwable t) {
            redisTemplate.delete(redisKey);
            throw t;
        }
    }
}