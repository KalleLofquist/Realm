package dev.realmframework.core.http;

import dev.realmframework.core.spi.HttpResponse;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Transport-level lifecycle checks: the virtual-thread executor is actually shut down on close
 * (daemon virtual threads would otherwise hide a leak from a non-daemon-thread scan), close is
 * idempotent, and the start guards hold.
 */
class JdkHttpTransportTest {

    @Test
    void executorIsShutDownAndTerminatedAfterClose() throws Exception {
        JdkHttpTransport transport = new JdkHttpTransport(0, 42);
        transport.handler(request -> new HttpResponse(200,
                Map.of("Content-Type", "text/plain"), "ok".getBytes(StandardCharsets.UTF_8)));
        transport.start();
        int port = transport.port();
        assertTrue(port > 0);

        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        var response = client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .timeout(Duration.ofSeconds(10))
                .build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());

        transport.close();

        ExecutorService executor = readExecutor(transport);
        assertNotNull(executor, "transport must hold its executor");
        assertTrue(executor.isShutdown(), "executor must be shut down after close()");
        assertTrue(executor.isTerminated(), "executor must be terminated after close()");

        transport.close(); // must be idempotent and not throw
    }

    @Test
    void startRequiresAHandlerAndCannotRunTwice() {
        JdkHttpTransport transport = new JdkHttpTransport(0, 42);
        assertThrows(IllegalStateException.class, transport::start, "start() without a handler must fail");
        assertThrows(IllegalStateException.class, transport::port, "port() before start() must fail");

        transport.handler(request -> new HttpResponse(204, Map.of(), new byte[0]));
        transport.start();
        try {
            assertThrows(IllegalStateException.class, transport::start, "second start() must fail");
            assertThrows(IllegalStateException.class,
                    () -> transport.handler(request -> new HttpResponse(204, Map.of(), new byte[0])),
                    "installing a handler after start() must fail");
        } finally {
            transport.close();
        }
    }

    @Test
    void closeBeforeStartIsSafeAndIdempotent() {
        JdkHttpTransport transport = new JdkHttpTransport(0, 42);
        transport.close();
        transport.close();
    }

    @Test
    void rejectsOutOfRangePorts() {
        assertThrows(IllegalArgumentException.class, () -> new JdkHttpTransport(-1, 42));
        assertThrows(IllegalArgumentException.class, () -> new JdkHttpTransport(65_536, 42));
    }

    @Test
    void throwingHandlerReturns500WithSeedHeader() throws Exception {
        JdkHttpTransport transport = new JdkHttpTransport(0, 1234);
        try {
            transport.handler(request -> {
                throw new RuntimeException("handler boom");
            });
            transport.start();
            int port = transport.port();
            HttpClient client = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
            var response = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                            .timeout(Duration.ofSeconds(10))
                            .build(),
                    BodyHandlers.ofString(StandardCharsets.UTF_8));
            assertEquals(500, response.statusCode());
            assertEquals("1234", response.headers().firstValue("X-Realm-Seed").orElse(null),
                    "transport fallback 500 must carry X-Realm-Seed from the constructor seed");
            assertTrue(response.body().contains("REALM-HTTP-004"), response.body());
        } finally {
            transport.close();
        }
    }

    private static ExecutorService readExecutor(JdkHttpTransport transport) throws Exception {
        Field field = JdkHttpTransport.class.getDeclaredField("executor");
        field.setAccessible(true);
        return (ExecutorService) field.get(transport);
    }
}
