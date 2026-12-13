package com.searchjob.chat.domain.model;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Monotonic RFC 9562 UUIDv7 generator so lexicographical string order matches creation time.
 * Enables single-index cursor pagination and O(1) read-receipt watermarks without extra sort fields.
 */
public final class TimeOrderedIdGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_SEQUENCE = 0x0FFF;

    private static long lastTimestampMs = -1L;
    private static int sequence = 0;

    private TimeOrderedIdGenerator() {
    }

    /**
     * Generates a time-ordered UUIDv7 string guaranteed monotonic within this JVM.
     */
    public static synchronized String nextId() {
        long nowMs = System.currentTimeMillis();
        if (nowMs == lastTimestampMs) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                nowMs = waitNextMillis(lastTimestampMs);
            }
        } else if (nowMs < lastTimestampMs) {
            nowMs = lastTimestampMs;
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                nowMs = waitNextMillis(lastTimestampMs);
            }
        } else {
            sequence = RANDOM.nextInt(256);
        }
        lastTimestampMs = nowMs;

        long msb = ((nowMs & 0xFFFFFFFFFFFFL) << 16)
                | (0x7000L)
                | (sequence & MAX_SEQUENCE);
        long lsb = (RANDOM.nextLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
        return new UUID(msb, lsb).toString();
    }

    private static long waitNextMillis(long previousMs) {
        long current = System.currentTimeMillis();
        while (current <= previousMs) {
            Thread.onSpinWait();
            current = System.currentTimeMillis();
        }
        return current;
    }
}
