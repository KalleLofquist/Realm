package dev.realmframework.core.diagnostics;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Diagnostics records at most {@link Diagnostics#MAX_RECORDED} entries, still prints overflow
 * diagnostics, and never exceeds the cap under concurrent emits.
 */
class DiagnosticsTest {

    @Test
    void sequentialOverflowKeepsTheCapButStillPrintsEveryDiagnostic() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Diagnostics diagnostics = new Diagnostics(new Advisor(AdvisorStyle.PLAIN),
                new PrintStream(buffer, true, StandardCharsets.UTF_8));
        int total = Diagnostics.MAX_RECORDED + 50;
        for (int i = 0; i < total; i++) {
            diagnostics.emit(diagnostic(code(i)));
        }

        List<RealmDiagnostic> recorded = diagnostics.recorded();
        assertEquals(Diagnostics.MAX_RECORDED, recorded.size());
        assertEquals(code(0), recorded.get(0).code());
        assertEquals(code(Diagnostics.MAX_RECORDED - 1), recorded.get(recorded.size() - 1).code());

        String output = buffer.toString(StandardCharsets.UTF_8);
        assertTrue(output.contains(code(total - 1)),
                "the last overflowing diagnostic must still be printed");
        assertTrue(output.lines().count() >= total,
                "every diagnostic including overflow must be printed; lines=" + output.lines().count());
    }

    @Test
    void concurrentEmitsNeverExceedTheRecordCap() throws Exception {
        Diagnostics diagnostics = new Diagnostics(new Advisor(AdvisorStyle.PLAIN),
                new PrintStream(OutputStream.nullOutputStream(), true, StandardCharsets.UTF_8));
        int threads = 8;
        int perThread = 500;
        AtomicInteger failures = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int t = 0; t < threads; t++) {
                int thread = t;
                futures.add(executor.submit(() -> {
                    for (int i = 0; i < perThread; i++) {
                        try {
                            diagnostics.emit(diagnostic(code(thread * perThread + i)));
                        } catch (Throwable failure) {
                            failures.incrementAndGet();
                        }
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS), "executor must terminate");
        }

        assertEquals(0, failures.get(), "concurrent emit must not throw");
        assertEquals(Diagnostics.MAX_RECORDED, diagnostics.recorded().size(),
                "concurrent emits must never record more than the cap");
    }

    private static RealmDiagnostic diagnostic(String code) {
        return new RealmDiagnostic(code, Severity.INFO, "technical " + code,
                "medieval " + code, "remedy " + code);
    }

    private static String code(int index) {
        return String.format("REALM-TEST-%04d", index);
    }
}
