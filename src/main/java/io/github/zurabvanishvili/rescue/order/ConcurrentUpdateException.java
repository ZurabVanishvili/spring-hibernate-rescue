package io.github.zurabvanishvili.rescue.order;

public class ConcurrentUpdateException extends RuntimeException {

    public ConcurrentUpdateException(int attempts, Throwable cause) {
        super("Stock was changed by concurrent orders; gave up after " + attempts + " attempts. Retry the request.",
                cause);
    }
}
