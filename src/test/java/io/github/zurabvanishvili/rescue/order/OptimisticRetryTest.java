package io.github.zurabvanishvili.rescue.order;

import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OptimisticRetryTest {

    private final OptimisticRetry retry = new OptimisticRetry(3, 0);

    @Test
    void retriesUntilTheWorkSucceeds() {
        AtomicInteger calls = new AtomicInteger();

        String result = retry.run(() -> {
            if (calls.incrementAndGet() < 3) {
                throw new ObjectOptimisticLockingFailureException("Product", 1L);
            }
            return "ok";
        });

        assertThat(result).isEqualTo("ok");
        assertThat(calls).hasValue(3);
    }

    @Test
    void givesUpAfterMaxAttempts() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> retry.run(() -> {
            calls.incrementAndGet();
            throw new ObjectOptimisticLockingFailureException("Product", 1L);
        })).isInstanceOf(ConcurrentUpdateException.class).hasMessageContaining("3 attempts");

        assertThat(calls).hasValue(3);
    }

    @Test
    void doesNotRetryOtherFailures() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(() -> retry.run(() -> {
            calls.incrementAndGet();
            throw new InsufficientStockException("SKU-1", 0, 1);
        })).isInstanceOf(InsufficientStockException.class);

        assertThat(calls).hasValue(1);
    }
}
