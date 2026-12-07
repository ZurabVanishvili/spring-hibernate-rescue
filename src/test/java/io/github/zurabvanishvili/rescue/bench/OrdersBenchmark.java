package io.github.zurabvanishvili.rescue.bench;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.zurabvanishvili.rescue.seed.DataSeeder;
import io.github.zurabvanishvili.rescue.seed.SeedResult;
import io.github.zurabvanishvili.rescue.seed.SeedSpec;
import io.github.zurabvanishvili.rescue.support.IntegrationTest;
import io.github.zurabvanishvili.rescue.support.SqlCapture;
import io.github.zurabvanishvili.rescue.support.SqlCaptureConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.DockerClientFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reproducible benchmark for the five defects. Run with {@code bench/run.sh <label>}; writes bench/out/<label>.json.
 * Not part of the normal build (only the "bench" Maven profile includes *Benchmark classes).
 */
@Import({SqlCaptureConfig.class, OrdersBenchmark.BenchConfig.class})
@TestPropertySource(properties = {"logging.level.root=WARN", "logging.level.org.springframework=WARN"})
class OrdersBenchmark extends IntegrationTest {

    private static final String LIST_PATH = "/orders?page=0&size=20&sort=createdAt,desc";

    @TestConfiguration(proxyBeanMethods = false)
    static class BenchConfig {

        @Bean
        AllocationRecorder allocationRecorder() {
            return new AllocationRecorder();
        }

        @Bean
        FilterRegistrationBean<AllocationRecorder> allocationRecorderRegistration(AllocationRecorder recorder) {
            FilterRegistrationBean<AllocationRecorder> registration = new FilterRegistrationBean<>(recorder);
            registration.addUrlPatterns("/orders", "/orders/*", "/products/*");
            return registration;
        }
    }

    @Autowired
    DataSeeder seeder;

    @Autowired
    SqlCapture sql;

    @Autowired
    AllocationRecorder allocations;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Environment environment;

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void run() throws Exception {
        String label = System.getProperty("bench.label", "local");
        int orders = Integer.getInteger("bench.orders", 100_000);
        int runs = Integer.getInteger("bench.runs", 3);
        int warmup = Integer.getInteger("bench.warmup", 20);
        int requests = Integer.getInteger("bench.requests", 50);
        int bulkRows = Integer.getInteger("bench.bulkRows", 50_000);
        int concurrentOrders = Integer.getInteger("bench.concurrentOrders", 200);
        int threads = Integer.getInteger("bench.threads", 32);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("label", label);
        result.put("timestamp", Instant.now().toString());
        result.put("machine", machine());

        SeedResult seed = seeder.seed(SeedSpec.forOrders(orders));
        result.put("seed", seed);
        System.out.printf("[bench] seeded %s%n", seed);

        result.put("listOrders", latencyBlock(LIST_PATH, warmup, runs, requests));
        result.put("orderDetails", latencyBlock("/orders/" + (orders / 2 + 1), warmup, runs, requests));
        result.put("openInView", environment.getProperty("spring.jpa.open-in-view", "true (Spring Boot default)"));
        result.put("concurrentOrders", concurrentOrders(runs, concurrentOrders, threads));
        result.put("bulkInsert", bulkInsert(runs, bulkRows));

        Path out = Path.of("bench", "out", label + ".json");
        Files.createDirectories(out.getParent());
        new ObjectMapper().findAndRegisterModules().enable(SerializationFeature.INDENT_OUTPUT)
                .writeValue(out.toFile(), result);
        System.out.println("[bench] wrote " + out.toAbsolutePath());
    }

    /** Warm-up, one instrumented request (statement count), then {@code runs} timed runs; median run by p50. */
    private Map<String, Object> latencyBlock(String path, int warmup, int runs, int requests) throws Exception {
        for (int i = 0; i < warmup; i++) {
            get(path);
        }
        sql.reset();
        get(path);
        int statements = sql.count();

        List<Map<String, Object>> runResults = new ArrayList<>();
        for (int run = 0; run < runs; run++) {
            allocations.reset();
            List<Double> latencies = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                long start = System.nanoTime();
                get(path);
                latencies.add((System.nanoTime() - start) / 1_000_000.0);
            }
            List<Long> allocated = allocations.await(requests);
            Map<String, Object> runResult = new LinkedHashMap<>();
            runResult.put("p50Ms", round(percentile(latencies, 50)));
            runResult.put("p95Ms", round(percentile(latencies, 95)));
            runResult.put("allocatedMbPerRequestMedian",
                    round(percentile(allocated.stream().map(b -> b / 1_048_576.0).toList(), 50)));
            runResults.add(runResult);
            System.out.printf("[bench] %s run %d: %s%n", path, run + 1, runResult);
        }
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("path", path);
        block.put("statementsPerRequest", statements);
        block.put("medianRun", medianBy(runResults, "p50Ms"));
        block.put("runs", runResults);
        return block;
    }

    /** {@code total} single-unit orders for one product from {@code threads} threads released by one latch. */
    private Map<String, Object> concurrentOrders(int runs, int total, int threads) throws Exception {
        List<Map<String, Object>> runResults = new ArrayList<>();
        for (int run = 0; run < runs; run++) {
            int initialStock = 1_000_000;
            jdbc.update("update products set stock = ? where id = 1", initialStock);
            CountDownLatch start = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            List<Future<Integer>> futures = new ArrayList<>();
            String body = "{\"customerId\":1,\"lines\":[{\"productId\":1,\"quantity\":1}]}";
            for (int i = 0; i < total; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return post("/orders", body).statusCode();
                }));
            }
            start.countDown();
            int created = 0;
            int conflicts = 0;
            int other = 0;
            for (Future<Integer> future : futures) {
                int status = future.get();
                if (status == 201) {
                    created++;
                } else if (status == 409) {
                    conflicts++;
                } else {
                    other++;
                }
            }
            pool.shutdown();
            int finalStock = jdbc.queryForObject("select stock from products where id = 1", Integer.class);
            Map<String, Object> runResult = new LinkedHashMap<>();
            runResult.put("requests", total);
            runResult.put("created", created);
            runResult.put("conflicts409", conflicts);
            runResult.put("otherStatus", other);
            runResult.put("unitsSold", created);
            runResult.put("stockDecrement", initialStock - finalStock);
            runResult.put("lostUpdates", created - (initialStock - finalStock));
            runResults.add(runResult);
            System.out.printf("[bench] concurrent orders run %d: %s%n", run + 1, runResult);
        }
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("threads", threads);
        block.put("medianRun", medianBy(runResults, "lostUpdates"));
        block.put("runs", runResults);
        return block;
    }

    /** One small warm-up import, then {@code runs} imports of {@code rows} products; median run by duration. */
    private Map<String, Object> bulkInsert(int runs, int rows) throws Exception {
        assertThat(post("/products/bulk", productsJson("W", 2_000)).statusCode()).isEqualTo(201);
        List<Map<String, Object>> runResults = new ArrayList<>();
        for (int run = 0; run < runs; run++) {
            String body = productsJson("R" + run, rows);
            sql.reset();
            long start = System.nanoTime();
            HttpResponse<String> response = post("/products/bulk", body);
            double millis = (System.nanoTime() - start) / 1_000_000.0;
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            List<SqlCapture.Execution> executions = sql.executions();
            List<SqlCapture.Execution> inserts = executions.stream().filter(e -> e.isInsertInto("products")).toList();
            Map<String, Object> runResult = new LinkedHashMap<>();
            runResult.put("rows", rows);
            runResult.put("millis", round(millis));
            runResult.put("jdbcExecutions", executions.size());
            runResult.put("insertExecutions", inserts.size());
            runResult.put("batchExecutions", inserts.stream().filter(SqlCapture.Execution::batch).count());
            runResult.put("rowsInBatches", inserts.stream().filter(SqlCapture.Execution::batch)
                    .mapToInt(SqlCapture.Execution::batchSize).sum());
            runResults.add(runResult);
            System.out.printf("[bench] bulk insert run %d: %s%n", run + 1, runResult);
        }
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("medianRun", medianBy(runResults, "millis"));
        block.put("runs", runResults);
        return block;
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(uri(path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(path + " -> " + response.body()).isEqualTo(200);
        return response;
    }

    private HttpResponse<String> post(String path, String json) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static String productsJson(String prefix, int rows) {
        StringBuilder json = new StringBuilder("{\"products\":[");
        for (int i = 0; i < rows; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"sku\":\"BENCH-").append(prefix).append('-').append(i)
                    .append("\",\"name\":\"Bench product ").append(i)
                    .append("\",\"price\":\"").append(1 + i % 500).append(".99\",\"stock\":100}");
        }
        return json.append("]}").toString();
    }

    private Map<String, Object> machine() {
        Map<String, Object> machine = new LinkedHashMap<>();
        machine.put("cpu", System.getProperty("bench.cpu", "[unknown: pass -Dbench.cpu]"));
        machine.put("logicalCores", Runtime.getRuntime().availableProcessors());
        machine.put("ramGb", System.getProperty("bench.ramGb", "[unknown: pass -Dbench.ramGb]"));
        machine.put("os", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        machine.put("java", System.getProperty("java.vm.name") + " " + System.getProperty("java.version"));
        machine.put("jvmMaxHeapMb", Runtime.getRuntime().maxMemory() / 1_048_576);
        var info = DockerClientFactory.instance().client().infoCmd().exec();
        machine.put("dockerMemoryGb", round(info.getMemTotal() / 1_073_741_824.0));
        machine.put("dockerServer", info.getServerVersion() + " (" + info.getOperatingSystem() + ")");
        machine.put("postgresImage", POSTGRES.getDockerImageName());
        return machine;
    }

    private static Map<String, Object> medianBy(List<Map<String, Object>> runs, String key) {
        List<Map<String, Object>> sorted = new ArrayList<>(runs);
        sorted.sort(Comparator.comparingDouble(r -> ((Number) r.get(key)).doubleValue()));
        return sorted.get(sorted.size() / 2);
    }

    /** Nearest-rank percentile. */
    private static double percentile(List<Double> values, int percentile) {
        List<Double> sorted = values.stream().sorted().toList();
        int rank = (int) Math.ceil(percentile / 100.0 * sorted.size());
        return sorted.get(Math.max(0, rank - 1));
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
