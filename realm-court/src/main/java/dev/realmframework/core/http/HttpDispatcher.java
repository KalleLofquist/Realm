package dev.realmframework.core.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.BanditRaidException;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.FamineException;
import dev.realmframework.core.HttpRoyalDispute;
import dev.realmframework.core.PeasantRebellionException;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.spi.HttpRequest;
import dev.realmframework.core.spi.HttpRequestHandler;
import dev.realmframework.core.spi.HttpResponse;
import dev.realmframework.guard.GuardRegistry;
import dev.realmframework.guard.GuardRequest;
import dev.realmframework.guard.GuardResponse;
import dev.realmframework.guard.GuardSettings;
import dev.realmframework.guard.RealmMetrics;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Routes requests, binds parameters, invokes Guild methods and maps outcomes to JSON responses.
 */
public final class HttpDispatcher implements HttpRequestHandler {

    public static final String SEED_HEADER = "X-Realm-Seed";
    public static final String CALAMITY_HEADER = "X-Realm-Calamity";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
    private static final String HEALTH_PATH = "/realm/health";
    private static final String METRICS_PATH = "/realm/metrics";
    private static final String[] HEALTH_SEGMENTS = {"realm", "health"};
    private static final String[] METRICS_SEGMENTS = {"realm", "metrics"};
    /** Maximum request body size accepted; the transport reads this same limit. */
    static final int MAX_BODY = 1024 * 1024;

    private record ApiError(String code, String message) {
    }

    private record HealthBody(String status, String kingdom, long seed) {
    }

    /** A dispatcher result together with the stable route label used for request metrics. */
    private record Handled(HttpResponse response, String routeLabel) {
    }

    private static final class BadRequestException extends RuntimeException {
        BadRequestException(String message) {
            super(message);
        }
    }

    private static final CalamityLedger EMPTY_LEDGER = new CalamityLedger() {
        @Override
        public List<CalamityLedger.Entry> entries() {
            return List.of();
        }

        @Override
        public int count() {
            return 0;
        }

        @Override
        public int capacity() {
            return 0;
        }

        @Override
        public long overflowCount() {
            return 0L;
        }

        @Override
        public void clear() {
        }
    };

    private final Router router;
    private final ObjectMapper mapper;
    private final long seed;
    private final Diagnostics diagnostics;
    private final GuardRegistry guards;
    private final GuardSettings settings;
    private final RealmMetrics metrics;
    private final String kingdomName;

    /**
     * Creates a dispatcher with no Royal Guards and the built-in health and metrics endpoints
     * disabled: every matched route is invoked directly.
     */
    public HttpDispatcher(Router router, ObjectMapper mapper, long seed, Diagnostics diagnostics) {
        this(router, mapper, seed, diagnostics, GuardRegistry.empty());
    }

    /**
     * Creates a dispatcher whose matched routes are wrapped by {@code guards} (in registry order)
     * before binding, validation and invocation, with the built-in health and metrics endpoints
     * disabled.
     */
    public HttpDispatcher(Router router, ObjectMapper mapper, long seed, Diagnostics diagnostics,
                          GuardRegistry guards) {
        this(router, mapper, seed, diagnostics, guards, GuardSettings.disabled(),
                new RealmMetrics(EMPTY_LEDGER), "");
    }

    /**
     * Creates the full dispatcher used by {@code Realm}: guarded routes plus the built-in health
     * and metrics endpoints governed by {@code settings} and recorded into {@code metrics}.
     *
     * @param kingdomName the simple name of the kingdom reported by the health endpoint
     */
    public HttpDispatcher(Router router, ObjectMapper mapper, long seed, Diagnostics diagnostics,
                          GuardRegistry guards, GuardSettings settings, RealmMetrics metrics,
                          String kingdomName) {
        this.router = Objects.requireNonNull(router, "router");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.seed = seed;
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.guards = Objects.requireNonNull(guards, "guards");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
        this.kingdomName = kingdomName == null ? "" : kingdomName;
    }

    @Override
    public HttpResponse handle(HttpRequest request) {
        Map<String, String> headers = newHeaders();
        Handled handled;
        try {
            if (request.body() != null && request.body().length > MAX_BODY) {
                handled = new Handled(error(413, DiagnosticCodes.HTTP_PAYLOAD_TOO_LARGE,
                        "Request body exceeds the 1 MiB limit.", headers), RealmMetrics.UNMATCHED_ROUTE);
            } else {
                handled = dispatch(request, headers);
            }
        } catch (BadRequestException e) {
            handled = new Handled(error(400, DiagnosticCodes.HTTP_BAD_REQUEST, e.getMessage(), headers),
                    RealmMetrics.UNMATCHED_ROUTE);
        } catch (Throwable t) {
            emitInternalError(request, t, null);
            handled = new Handled(error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court failed to fulfill the decree.", headers), RealmMetrics.UNMATCHED_ROUTE);
        }
        metrics.record(request.method(), handled.routeLabel(), handled.response().status());
        return handled.response();
    }

    private Handled dispatch(HttpRequest request, Map<String, String> headers) {
        Handled builtIn = dispatchBuiltIn(request, headers);
        if (builtIn != null) {
            return builtIn;
        }
        Router.Match match = router.match(request.method(), request.path());
        switch (match.status()) {
            case NOT_FOUND:
                return new Handled(error(404, DiagnosticCodes.HTTP_NOT_FOUND,
                        "No royal decree answers to " + request.method() + " " + request.path() + ".", headers),
                        RealmMetrics.UNMATCHED_ROUTE);
            case METHOD_NOT_ALLOWED: {
                headers.put("Allow", String.join(", ", match.allowedMethods()));
                return new Handled(error(405, DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED,
                        "The decree at " + request.path() + " does not permit " + request.method() + ".", headers),
                        RealmMetrics.UNMATCHED_ROUTE);
            }
            case BAD_REQUEST:
                return new Handled(error(400, DiagnosticCodes.HTTP_BAD_REQUEST,
                        "Malformed percent-encoding in request path " + request.path() + ".", headers),
                        RealmMetrics.UNMATCHED_ROUTE);
            case FOUND:
                return dispatchMatched(request, match, headers);
            default:
                throw new IllegalStateException("Unhandled match status " + match.status());
        }
    }

    /**
     * Serves the reserved built-in framework endpoints before user route matching, bypassing user
     * guards, request validation and calamity interception. The path is matched with the Router's
     * percent-decoding rules, so an encoded path such as {@code /realm/%68ealth} still selects the
     * built-in endpoint and is recorded under the canonical route label ({@code GET /realm/health}).
     * Returns {@code null} when the request is not for an enabled built-in endpoint, so normal
     * routing applies.
     */
    private Handled dispatchBuiltIn(HttpRequest request, Map<String, String> headers) {
        String rawPath = request.path();
        boolean health = matchesBuiltInPath(rawPath, HEALTH_SEGMENTS);
        boolean metrics = !health && matchesBuiltInPath(rawPath, METRICS_SEGMENTS);
        if (!health && !metrics) {
            return null;
        }
        String canonicalPath = health ? HEALTH_PATH : METRICS_PATH;
        if (health) {
            if (!settings.healthEnabled()) {
                return null;
            }
            if (!isGet(request.method())) {
                return builtInMethodNotAllowed(request, canonicalPath, headers);
            }
            return new Handled(healthResponse(headers), builtInRouteLabel(request.method(), canonicalPath));
        }
        if (!settings.metricsEnabled()) {
            return null;
        }
        if (!isGet(request.method())) {
            return builtInMethodNotAllowed(request, canonicalPath, headers);
        }
        return new Handled(metricsResponse(headers), builtInRouteLabel(request.method(), canonicalPath));
    }

    private Handled builtInMethodNotAllowed(HttpRequest request, String path, Map<String, String> headers) {
        headers.put("Allow", "GET");
        return new Handled(error(405, DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED,
                "The royal endpoint at " + path + " does not permit " + request.method() + ".", headers),
                builtInRouteLabel(request.method(), path));
    }

    /**
     * Matches the request path against a built-in endpoint using the Router's rules: the path is
     * split on {@code '/'} as received and each segment is percent-decoded as UTF-8, so
     * {@code /realm/%68ealth} selects {@code /realm/health} while an encoded slash
     * ({@code /realm%2Fhealth}) stays one segment and does not match. Malformed percent-encoding
     * does not match (normal routing then reports the 400).
     */
    private static boolean matchesBuiltInPath(String rawPath, String[] expectedSegments) {
        if (rawPath == null || rawPath.isEmpty() || rawPath.charAt(0) != '/') {
            return false;
        }
        int query = rawPath.indexOf('?');
        String path = query >= 0 ? rawPath.substring(0, query) : rawPath;
        if (path.equals("/")) {
            return expectedSegments.length == 0;
        }
        String[] rawSegments = path.substring(1).split("/", -1);
        if (rawSegments.length != expectedSegments.length) {
            return false;
        }
        for (int i = 0; i < rawSegments.length; i++) {
            String decoded;
            try {
                decoded = decodePathSegment(rawSegments[i]);
            } catch (IllegalArgumentException e) {
                return false;
            }
            if (!expectedSegments[i].equals(decoded)) {
                return false;
            }
        }
        return true;
    }

    /** Percent-decodes one path segment as UTF-8, keeping {@code '+'} a literal plus. */
    private static String decodePathSegment(String segment) {
        if (segment.indexOf('%') < 0) {
            return segment;
        }
        return URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static boolean isGet(String method) {
        return "GET".equalsIgnoreCase(method);
    }

    private static String builtInRouteLabel(String method, String path) {
        String normalized = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        return (normalized.isEmpty() ? "UNKNOWN" : normalized) + " " + path;
    }

    private HttpResponse healthResponse(Map<String, String> headers) {
        headers.put("Content-Type", JSON_CONTENT_TYPE);
        byte[] body;
        try {
            body = mapper.writeValueAsBytes(new HealthBody("UP", kingdomName, seed));
        } catch (JsonProcessingException e) {
            // Serializing a three-field record should never fail; surface it as an internal error
            // (500 REALM-HTTP-004 with X-Realm-Seed) rather than a misleading body.
            throw new IllegalStateException("The Royal Court could not inscribe the health report.", e);
        }
        return new HttpResponse(200, headers, body);
    }

    private HttpResponse metricsResponse(Map<String, String> headers) {
        headers.put("Content-Type", JSON_CONTENT_TYPE);
        byte[] body;
        try {
            // Snapshot before the dispatcher records this metrics request itself.
            body = mapper.writeValueAsBytes(metrics.snapshot());
        } catch (JsonProcessingException e) {
            // Never answer 200 with an error body: fall through to the internal error mapping.
            throw new IllegalStateException("The Royal Court could not inscribe the metrics.", e);
        }
        return new HttpResponse(200, headers, body);
    }

    private Handled dispatchMatched(HttpRequest request, Router.Match match, Map<String, String> headers) {
        Route route = match.route();
        String routeLabel = route.httpMethod().name() + " " + route.pathPattern();
        try {
            HttpResponse response = guards.isEmpty()
                    ? invokeRoute(request, route, match.pathVariables(), headers)
                    : invokeGuardedRoute(request, route, match.pathVariables(), headers);
            return new Handled(response, routeLabel);
        } catch (BadRequestException e) {
            return new Handled(error(400, DiagnosticCodes.HTTP_BAD_REQUEST, e.getMessage(), headers), routeLabel);
        } catch (Throwable t) {
            emitInternalError(request, t, null);
            return new Handled(error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court failed to fulfill the decree.", headers), routeLabel);
        }
    }

    /**
     * Runs the registered Royal Guard chain around the route pipeline for a matched route.
     * Guards do not run for unmatched methods/paths, malformed paths or oversized bodies.
     *
     * <p>A calamity response that the chain already produced (a response carrying
     * {@code X-Realm-Calamity}) always wins over a guard failure: guard failures that were
     * suppressed by a calamity are still emitted as diagnostics, but the calamity response is
     * returned with {@code X-Realm-Seed}.
     */
    private HttpResponse invokeGuardedRoute(HttpRequest request, Route route,
                                            Map<String, String> pathVariables, Map<String, String> headers) {
        GuardRequest guardRequest = new GuardRequest(
                request.method(), request.path(), request.rawQuery(), request.headers(), request.body(),
                route.pathPattern(), route.httpMethod().name(), route.method());
        Supplier<GuardResponse> downstream = () -> invokeDownstream(request, route, pathVariables);
        GuardResponse guarded;
        try {
            guarded = guards.execute(guardRequest, downstream, diagnostics::emit);
        } catch (HttpRoyalDispute dispute) {
            return error(dispute.statusCode(), dispute.code(), dispute.getMessage(), headers);
        } catch (RealmDispute dispute) {
            diagnostics.emit(dispute.diagnostic());
            return error(500, dispute.diagnostic().code(), dispute.diagnostic().medieval(), headers);
        }
        Map<String, String> finalHeaders = new LinkedHashMap<>(guarded.headers());
        finalHeaders.put(SEED_HEADER, Long.toString(seed));
        return new HttpResponse(guarded.status(), finalHeaders, guarded.body());
    }

    /**
     * The guarded pipeline's downstream: binds path/body/query arguments, validates, invokes the
     * decree and maps outcomes to a {@link GuardResponse}. Binding and unexpected failures are
     * mapped here (not thrown) so guards observe the final response and calmer calamity headers.
     */
    private GuardResponse invokeDownstream(HttpRequest request, Route route,
                                           Map<String, String> pathVariables) {
        try {
            return toGuardResponse(invokeRoute(request, route, pathVariables, newHeaders()));
        } catch (BadRequestException e) {
            return toGuardResponse(error(400, DiagnosticCodes.HTTP_BAD_REQUEST,
                    e.getMessage(), newHeaders()));
        } catch (RuntimeException e) {
            emitInternalError(request, e, route);
            return toGuardResponse(error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court failed to fulfill the decree.", newHeaders()));
        }
    }

    private static GuardResponse toGuardResponse(HttpResponse response) {
        return new GuardResponse(response.status(), response.headers(), response.body());
    }

    private Map<String, String> newHeaders() {
        Map<String, String> fresh = new LinkedHashMap<>();
        fresh.put(SEED_HEADER, Long.toString(seed));
        return fresh;
    }

    private HttpResponse invokeRoute(HttpRequest request, Route route, Map<String, String> pathVariables,
                                     Map<String, String> headers) {
        Object[] args = new Object[route.parameterTypes().length];
        for (int i = 0; i < route.variableNames().size(); i++) {
            String variableName = route.variableNames().get(i);
            int paramIdx = route.pathVariableIndices().get(i);
            String rawValue = pathVariables.get(variableName);
            try {
                args[paramIdx] = Route.convertPathValue(rawValue, route.parameterTypes()[paramIdx], variableName);
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("Invalid path parameter '{" + variableName + "}': " + e.getMessage());
            }
        }
        int bodyIndex = route.bodyParamIndex();
        if (bodyIndex >= 0) {
            byte[] body = request.body();
            if (body == null || body.length == 0) {
                throw new BadRequestException("Request body is required for " + request.method() + " "
                        + route.pathPattern() + ".");
            }
            try {
                args[bodyIndex] = mapper.readValue(body, route.parameterTypes()[bodyIndex]);
            } catch (JsonProcessingException e) {
                throw new BadRequestException("Malformed JSON request body: " + e.getOriginalMessage());
            } catch (IOException e) {
                throw new BadRequestException("Malformed JSON request body: " + e.getMessage());
            }
        }

        // Bind @QueryParam parameters
        if (!route.queryParamBindings().isEmpty()) {
            Map<String, String> queryParams = parseQueryString(request.rawQuery());
            for (Route.QueryParamBinding binding : route.queryParamBindings()) {
                String rawValue = queryParams.get(binding.name());
                if (rawValue == null) {
                    throw new BadRequestException("Missing required query parameter '" + binding.name() + "'.");
                }
                try {
                    args[binding.paramIndex()] = Route.convertPathValue(rawValue, binding.type(), binding.name());
                } catch (IllegalArgumentException e) {
                    throw new BadRequestException(
                            "Invalid query parameter '" + binding.name() + "': " + e.getMessage());
                }
            }
        }

        List<String> violations = route.validateArguments(args);
        if (!violations.isEmpty()) {
            return error(400, DiagnosticCodes.GUARD_VALIDATION_FAILED,
                    "By order of the Royal Guard, the petition was refused: "
                            + String.join("; ", violations) + ".", headers);
        }

        Object result;
        try {
            result = route.method().invoke(route.beanInstance(), args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return mapInvocationFailure(request, route, cause, headers);
        } catch (IllegalAccessException | IllegalArgumentException e) {
            emitInternalError(request, e, route);
            return error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court failed to fulfill the decree.", headers);
        }

        if (route.method().getReturnType() == void.class) {
            return new HttpResponse(204, headers, new byte[0]);
        }
        try {
            byte[] body = mapper.writeValueAsBytes(result);
            headers.put("Content-Type", JSON_CONTENT_TYPE);
            return new HttpResponse(200, headers, body);
        } catch (JsonProcessingException e) {
            emitInternalError(request, e, route);
            return error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court could not inscribe the response.", headers);
        }
    }

    private HttpResponse mapInvocationFailure(HttpRequest request, Route route, Throwable cause,
                                              Map<String, String> headers) {
        // Dragon attack always wins: 503 + X-Realm-Calamity regardless of what the Guild would have thrown.
        DragonAttackException dragon = findCause(cause, DragonAttackException.class);
        if (dragon != null) {
            headers.put(CALAMITY_HEADER, "DRAGON_ATTACK");
            RealmDiagnostic diagnostic = dragon.diagnostic();
            return error(503, diagnostic.code(), diagnostic.medieval(), headers);
        }
        PeasantRebellionException rebellion = findCause(cause, PeasantRebellionException.class);
        if (rebellion != null) {
            headers.put(CALAMITY_HEADER, "PEASANT_REBELLION");
            RealmDiagnostic diagnostic = rebellion.diagnostic();
            return error(503, diagnostic.code(), diagnostic.medieval(), headers);
        }
        FamineException famine = findCause(cause, FamineException.class);
        if (famine != null) {
            headers.put(CALAMITY_HEADER, "FAMINE");
            RealmDiagnostic diagnostic = famine.diagnostic();
            return error(503, diagnostic.code(), diagnostic.medieval(), headers);
        }
        BanditRaidException bandit = findCause(cause, BanditRaidException.class);
        if (bandit != null) {
            headers.put(CALAMITY_HEADER, "BANDIT_RAID");
            RealmDiagnostic diagnostic = bandit.diagnostic();
            return error(503, diagnostic.code(), diagnostic.medieval(), headers);
        }
        HttpRoyalDispute httpDispute = findCause(cause, HttpRoyalDispute.class);
        if (httpDispute != null) {
            return error(httpDispute.statusCode(), httpDispute.code(), httpDispute.getMessage(), headers);
        }
        RealmDispute dispute = findCause(cause, RealmDispute.class);
        if (dispute != null) {
            diagnostics.emit(dispute.diagnostic());
            return error(500, dispute.diagnostic().code(), dispute.diagnostic().medieval(), headers);
        }
        emitInternalError(request, cause, route);
        return error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                "The Royal Court failed to fulfill the decree.", headers);
    }

    private void emitInternalError(HttpRequest request, Throwable error, Route route) {
        String where = route == null ? "" : " in " + route.method().getDeclaringClass().getName()
                + "#" + route.method().getName() + "()";
        diagnostics.emit(new RealmDiagnostic(
                DiagnosticCodes.HTTP_INTERNAL_ERROR,
                Severity.ERROR,
                "Unhandled " + error + " while serving " + request.method() + " " + request.path() + where + ".",
                "The Royal Court stumbled over an unhandled dispute while reading a petition.",
                "Inspect the diagnostic and the stack trace of the offending Guild method, then teach the court to handle it."));
    }

    private HttpResponse error(int status, String code, String message, Map<String, String> headers) {
        headers.put("Content-Type", JSON_CONTENT_TYPE);
        byte[] body;
        try {
            body = mapper.writeValueAsBytes(new ApiError(code, message));
        } catch (JsonProcessingException e) {
            body = ("{\"code\":\"" + code + "\",\"message\":\"Internal error\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return new HttpResponse(status, headers, body);
    }

    /**
     * Parses a raw query string (without the leading '?') into a name-to-value map.
     * Values are percent-decoded as UTF-8. Returns an empty map if rawQuery is null or empty.
     * Malformed percent-encoding in a name or value throws {@link BadRequestException} (400).
     *
     * <p>Note: {@link java.net.URLDecoder} treats {@code '+'} as a space (form encoding);
     * in a URI query string {@code '+'} is technically a literal plus. This is a known
     * limitation accepted for M2 and may be corrected in a later milestone.
     */
    private static Map<String, String> parseQueryString(String rawQuery) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return result;
        }
        for (String pair : rawQuery.split("&", -1)) {
            int eq = pair.indexOf('=');
            String name;
            String value;
            if (eq < 0) {
                name = decodeQueryComponent(pair);
                value = "";
            } else {
                name = decodeQueryComponent(pair.substring(0, eq));
                value = decodeQueryComponent(pair.substring(eq + 1));
            }
            if (!name.isEmpty()) {
                result.putIfAbsent(name, value);
            }
        }
        return result;
    }

    /**
     * Percent-decodes one query string component as UTF-8.
     *
     * @throws BadRequestException on malformed percent-encoding
     */
    private static String decodeQueryComponent(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Malformed percent-encoding in query string: " + s);
        }
    }

    private static <T extends Throwable> T findCause(Throwable throwable, Class<T> type) {
        Throwable current = throwable;
        int guard = 0;
        while (current != null && guard++ < 64) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return null;
    }
}
