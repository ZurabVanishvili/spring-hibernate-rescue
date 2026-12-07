package io.github.zurabvanishvili.rescue.bench;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * Bench-only servlet filter: records the bytes allocated on the request thread while the request is handled
 * (com.sun.management.ThreadMXBean#getCurrentThreadAllocatedBytes before and after the filter chain).
 */
class AllocationRecorder extends OncePerRequestFilter {

    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    private final List<Long> samples = new ArrayList<>();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long before = THREADS.getCurrentThreadAllocatedBytes();
        try {
            chain.doFilter(request, response);
        } finally {
            long allocated = THREADS.getCurrentThreadAllocatedBytes() - before;
            synchronized (samples) {
                samples.add(allocated);
                samples.notifyAll();
            }
        }
    }

    void reset() {
        synchronized (samples) {
            samples.clear();
        }
    }

    /** Waits until {@code expected} requests have been recorded and returns their samples. */
    List<Long> await(int expected) throws InterruptedException {
        synchronized (samples) {
            long deadline = System.currentTimeMillis() + 10_000;
            while (samples.size() < expected && System.currentTimeMillis() < deadline) {
                samples.wait(100);
            }
            return List.copyOf(samples);
        }
    }
}
