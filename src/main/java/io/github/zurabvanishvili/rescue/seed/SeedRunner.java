package io.github.zurabvanishvili.rescue.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Runs the seeder and exits: {@code java -jar app.jar --spring.profiles.active=seed --seed.orders=100000}.
 */
@Component
@Profile("seed")
public class SeedRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedRunner.class);

    private final DataSeeder seeder;
    private final int orders;

    public SeedRunner(DataSeeder seeder, @Value("${seed.orders:100000}") int orders) {
        this.seeder = seeder;
        this.orders = orders;
    }

    @Override
    public void run(String... args) {
        SeedResult result = seeder.seed(SeedSpec.forOrders(orders));
        log.info("Seeded {} customers, {} products, {} orders, {} order lines in {} ms", result.customers(),
                result.products(), result.orders(), result.orderLines(), result.millis());
    }
}
