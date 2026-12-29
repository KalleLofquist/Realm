package dev.realmframework.core.http;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.spi.HttpRequest;
import dev.realmframework.core.spi.HttpRequestHandler;
import dev.realmframework.core.spi.HttpResponse;
import dev.realmframework.core.spi.HttpTransport;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * JDK {@code com.sun.net.httpserver.HttpServer} transport on a virtual-thread executor. The seed
 * is only used to stamp {@code X-Realm-Seed} on the transport-level fallback 500 returned when
 * handling fails before the dispatcher produces a response (including when the installed handler
 * itself throws).
 */
public final class JdkHttpTransport implements HttpTransport {

    private static final byte[] FALLBACK_ERROR =
            ("{\"code\":\"" + DiagnosticCodes.HTTP_INTERNAL_ERROR
                    + "\",\"message\":\"The Royal Court failed to fulfill the decree.\"}")
                    .getBytes(StandardCharsets.UTF_8);

    private final int requestedPort;
    private final long seed;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile HttpRequestHandler handler;
    private HttpServer server;
    private ExecutorService executor;
    private volatile int boundPort = -1;

    /**
     * Creates a transport listening on {@code port} (0 for an ephemeral port) that stamps
     * {@code seed} on transport-level fallback 500 responses.
     */
    public JdkHttpTransport(int port, long seed) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port out of range: " + port);
        }
        this.requestedPort = port;
        this.seed = seed;
    }

    @Override
    public synchronized void handler(HttpRequestHandler handler) {
        if (server != null) {
            throw new IllegalStateException("Transport already started");
        }
        this.handler = Objects.requireNonNull(handler, "handler");
    }

    @Override
    public synchronized void start() {
        if (closed.get()) {
            throw new IllegalStateException("Transport has been closed");
        }
        if (server != null) {
            throw new IllegalStateException("Transport already started");
        }
        if (handler == null) {
            throw new IllegalStateException("No request handler installed");
        }
        HttpServer created;
        try {
            created = HttpServer.create(new InetSocketAddress(requestedPort), 0);
        } catch (IOException e) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.HTTP_BIND_FAILED,
                    Severity.ERROR,
                    "Could not bind the Royal Court to port " + requestedPort + ": " + e.getMessage(),
                    "The gates of the Royal Court could not be opened on port " + requestedPort + ".",
                    "Choose another port with Realm.builder().port(...), or stop whatever occupies port "
                            + requestedPort + "."), e);
        }
        ExecutorService createdExecutor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            created.setExecutor(createdExecutor);
            created.createContext("/", this::handleExchange);
            created.start();
        } catch (RuntimeException | Error e) {
            created.stop(0);
            createdExecutor.shutdownNow();
            throw e;
        }
        executor = createdExecutor;
        server = created;
        boundPort = created.getAddress().getPort();
    }

    @Override
    public int port() {
        if (boundPort < 0) {
            throw new IllegalStateException("Transport is not started");
        }
        return boundPort;
    }

    @Override
    public synchronized void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        HttpServer currentServer = server;
        if (currentServer != null) {
            currentServer.stop(0);
        }
        ExecutorService currentExecutor = executor;
        if (currentExecutor != null) {
            currentExecutor.shutdownNow();
            try {
                currentExecutor.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void handleExchange(HttpExchange exchange) {
        try {
            HttpResponse response;
            try {
                byte[] body = exchange.getRequestBody().readNBytes(HttpDispatcher.MAX_BODY + 1);
                String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
                String path = exchange.getRequestURI().getRawPath();
                String rawQuery = exchange.getRequestURI().getRawQuery();
                Map<String, List<String>> headers = copyHeaders(exchange.getRequestHeaders());
                HttpRequest request = new HttpRequest(method, path, rawQuery, headers, body);
                response = handler.handle(request);
            } catch (Throwable t) {
                response = new HttpResponse(
                        500,
                        Map.of(
                                HttpDispatcher.SEED_HEADER, Long.toString(seed),
                                "Content-Type", "application/json; charset=utf-8"),
                        FALLBACK_ERROR);
            }
            writeResponse(exchange, response);
        } catch (IOException ignored) {
            // Client went away or response could not be written; nothing useful to do in M0.
        } finally {
            exchange.close();
        }
    }

    private static Map<String, List<String>> copyHeaders(Headers source) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        source.forEach((name, values) -> copy.put(name, List.copyOf(new ArrayList<>(values))));
        return Collections.unmodifiableMap(copy);
    }

    private static void writeResponse(HttpExchange exchange, HttpResponse response) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        response.headers().forEach(headers::set);
        byte[] body = response.body() == null ? new byte[0] : response.body();
        int status = response.status();
        if (status == 204 || body.length == 0) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
