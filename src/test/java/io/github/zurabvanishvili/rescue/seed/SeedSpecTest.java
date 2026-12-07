package io.github.zurabvanishvili.rescue.seed;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class SeedSpecTest {

    @Test
    void scalesCustomersAndProductsWithOrders() {
        SeedSpec spec = SeedSpec.forOrders(100_000);

        assertThat(spec.customers()).isEqualTo(10_000);
        assertThat(spec.products()).isEqualTo(2_000);
        assertThat(spec.randomSeed()).isEqualTo(SeedSpec.DEFAULT_RANDOM_SEED);
    }

    @Test
    void keepsMinimumsForSmallDataSets() {
        SeedSpec spec = SeedSpec.forOrders(30);

        assertThat(spec.customers()).isEqualTo(10);
        assertThat(spec.products()).isEqualTo(20);
    }

    @Test
    void rejectsEmptyCatalog() {
        assertThatIllegalArgumentException().isThrownBy(() -> new SeedSpec(1, 0, 10, 1));
    }
}
