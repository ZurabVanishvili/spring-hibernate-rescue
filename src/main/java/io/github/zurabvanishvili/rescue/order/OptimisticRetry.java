package io.github.zurabvanishvili.rescue.order;

import org.springframework.dao.OptimisticLockingFailureException;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Re-runs a unit of work (its own transaction) when it loses an optimistic-locking race, with a short
 * jittered back-off. After {@code maxAttempts} losses it gives up with {@link ConcurrentUpdateException}.
 */
class OptimisticRetry {

    private final int maxAttempts;
    private final long maxBackoffMillis;

    OptimisticRetry(int maxAttempts, long maxBackoffMillis) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
        this.maxAttempts = maxAttempts;
        this.maxBackoffMillis = maxBackoffMillis;
    }

    <T> T run(Supplier<T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return work.get();
            } catch (OptimisticLockingFailureException e) {
                if (attempt >= maxAttempts) {
                    throw new ConcurrentUpdateException(attempt, e);
                }
                backOff(attempt);
            }
        }
    }

    private void backOff(int attempt) {
        if (maxBackoffMillis <= 0) {
            return;
        }
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(1, maxBackoffMillis * attempt + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConcurrentUpdateException(attempt, e);
        }
    }
}
