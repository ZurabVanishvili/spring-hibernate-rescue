package io.github.zurabvanishvili.rescue.seed;

/**
 * Size and random seed of a synthetic data set. The same spec always produces the same rows.
 */
public record SeedSpec(int customers, int products, int orders, long randomSeed) {

    public static final long DEFAULT_RANDOM_SEED = 42L;

    public SeedSpec {
        if (customers < 1 || products < 1 || orders < 0) {
            throw new IllegalArgumentException("customers and products must be >= 1, orders >= 0");
        }
    }

    /** One customer per 10 orders and one product per 50 orders (between 20 and 2,000). */
    public static SeedSpec forOrders(int orders) {
        return new SeedSpec(Math.max(10, orders / 10), Math.clamp(orders / 50, 20, 2_000), orders,
                DEFAULT_RANDOM_SEED);
    }
}
