package dev.realmframework.core;

import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.minimal.MinimalKingdom;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lifecycle guarantees: idempotent close, port release, no leaked non-daemon threads, and a clean
 * failure when startup cannot bind (including no half-started server left behind).
 */
class LifecycleTest {

    @AfterEach
    void restoreProperty() {
        System.clearProperty(DragonAttack.PROBABILITY_PROPERTY);
    }

    @Test
    void closeIsIdempotentAndReleasesThePort() throws Exception {
        RealmHandle handle = Realm.builder().seed(7).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class);
        int port = handle.port();
        assertTrue(port > 0);

        handle.close();
        assertTrue(((RealmRuntime) handle).closed(), "handle must report closed");
        handle.close(); // second close must be a no-op
        handle.close(); // third close for good measure

        assertPortRebindable(port);
    }

    @Test
    void noNonDaemonThreadsRemainAfterClose() throws Exception {
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        Set<Long> baseline = nonDaemonThreadIds();

        RealmHandle handle = Realm.builder().seed(7).port(0).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class);
        int port = handle.port();
        assertEquals(200, get(port, "/decree/omen").statusCode());
        handle.close();

        List<String> leaked = awaitNoNewNonDaemonThreads(baseline, Duration.ofSeconds(5));
        assertTrue(leaked.isEmpty(), "leaked non-daemon threads after close(): " + leaked);
        assertTrue(namedThreadsContaining("HTTP-Dispatcher").isEmpty(),
                "the HttpServer dispatcher thread must be stopped");
    }

    @Test
    void failedStartupOnAnOccupiedPortLeavesNoThreadsAndKeepsThePortUsable() throws Exception {
        Set<Long> baseline = nonDaemonThreadIds();
        int port;
        try (ServerSocket blocker = new ServerSocket(0)) {
            port = blocker.getLocalPort();
            RealmDispute dispute = assertThrows(RealmDispute.class,
                    () -> Realm.builder().port(port).banner(Banner.OFF).establish(MinimalKingdom.class));
            assertEquals(DiagnosticCodes.HTTP_BIND_FAILED, dispute.diagnostic().code());
        }

        List<String> leaked = awaitNoNewNonDaemonThreads(baseline, Duration.ofSeconds(5));
        assertTrue(leaked.isEmpty(), "a failed boot leaked non-daemon threads: " + leaked);

        // The port must be free again: a failed boot must not leave a half-bound server behind.
        try (RealmHandle handle = Realm.builder().port(port).banner(Banner.OFF)
                .establish(MinimalKingdom.class)) {
            assertEquals(port, handle.port());
        }
    }

    private static void assertPortRebindable(int port) throws Exception {
        RuntimeException last = null;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            try (ServerSocket rebind = new ServerSocket()) {
                rebind.setReuseAddress(true);
                rebind.bind(new InetSocketAddress("127.0.0.1", port));
                assertTrue(rebind.isBound());
                return;
            } catch (RuntimeException | java.io.IOException e) {
                last = new RuntimeException(e);
                Thread.sleep(25);
            }
        }
        throw new AssertionError("port " + port + " was not released after close()", last);
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Set<Long> nonDaemonThreadIds() {
        Set<Long> ids = new HashSet<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.isAlive() && !thread.isDaemon()) {
                ids.add(thread.threadId());
            }
        }
        return ids;
    }

    private static List<String> awaitNoNewNonDaemonThreads(Set<Long> baseline, Duration timeout)
            throws InterruptedException {
        List<String> leaked = List.of();
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            leaked = Thread.getAllStackTraces().keySet().stream()
                    .filter(thread -> thread.isAlive() && !thread.isDaemon())
                    .filter(thread -> !baseline.contains(thread.threadId()))
                    .map(Thread::getName)
                    .collect(Collectors.toList());
            if (leaked.isEmpty()) {
                return leaked;
            }
            Thread.sleep(25);
        }
        return leaked;
    }

    private static List<String> namedThreadsContaining(String fragment) {
        return Thread.getAllStackTraces().keySet().stream()
                .filter(Thread::isAlive)
                .filter(thread -> thread.getName().contains(fragment))
                .map(Thread::getName)
                .collect(Collectors.toList());
    }
}
