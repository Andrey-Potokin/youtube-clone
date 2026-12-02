package com.youtubeclone.security;

import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginRateLimiter {

    private static final int MAX_ATTEMPTS_PER_WINDOW = 20;
    private static final long WINDOW_MS = 60_000;

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        Bucket bucket = buckets.compute(key, (ignored, existing) -> {
            if (existing == null || now - existing.windowStartMs() >= WINDOW_MS) {
                return new Bucket(now, 1);
            }
            if (existing.count() >= MAX_ATTEMPTS_PER_WINDOW) {
                return existing;
            }
            return new Bucket(existing.windowStartMs(), existing.count() + 1);
        });
        return bucket.count() <= MAX_ATTEMPTS_PER_WINDOW;
    }

    private record Bucket(long windowStartMs, int count) {
    }
}