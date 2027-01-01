package dev.realmframework.core.http;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.BanditRaidException;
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

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Routes requests, binds parameters, invokes Guild methods and maps outcomes to JSON responses.
 */
public final class HttpDispatcher implements HttpRequestHandler {

    public static final String SEED_HEADER = "X-Realm-Seed";
    public static final String CALAMITY_HEADER = "X-Realm-Calamity";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
    /** Maximum request body size accepted; the transport reads this same limit. */
    static final int MAX_BODY = 1024 * 1024;

    private record ApiError(String code, String message) {
    }

    private static final class BadRequestException extends RuntimeException {
        BadRequestException(String message) {
            super(message);
        }
    }

    private final Router router;
    private final ObjectMapper mapper;
    private final long seed;
    private final Diagnostics diagnostics;

    public HttpDispatcher(Router router, ObjectMapper mapper, long seed, Diagnostics diagnostics) {
        this.router = Objects.requireNonNull(router, "router");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.seed = seed;
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
    }

    @Override
    public HttpResponse handle(HttpRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(SEED_HEADER, Long.toString(seed));
        try {
            if (request.body() != null && request.body().length > MAX_BODY) {
                return error(413, DiagnosticCodes.HTTP_PAYLOAD_TOO_LARGE,
                        "Request body exceeds the 1 MiB limit.", headers);
            }
            return dispatch(request, headers);
        } catch (BadRequestException e) {
            return error(400, DiagnosticCodes.HTTP_BAD_REQUEST, e.getMessage(), headers);
        } catch (Throwable t) {
            emitInternalError(request, t, null);
            return error(500, DiagnosticCodes.HTTP_INTERNAL_ERROR,
                    "The Royal Court failed to fulfill the decree.", headers);
        }
    }

    private HttpResponse dispatch(HttpRequest request, Map<String, String> headers) {
        Router.Match match = router.match(request.method(), request.path());
        switch (match.status()) {
            case NOT_FOUND:
                return error(404, DiagnosticCodes.HTTP_NOT_FOUND,
                        "No royal decree answers to " + request.method() + " " + request.path() + ".", headers);
            case METHOD_NOT_ALLOWED: {
                headers.put("Allow", String.join(", ", match.allowedMethods()));
                return error(405, DiagnosticCodes.HTTP_METHOD_NOT_ALLOWED,
                        "The decree at " + request.path() + " does not permit " + request.method() + ".", headers);
            }
            case BAD_REQUEST:
                return error(400, DiagnosticCodes.HTTP_BAD_REQUEST,
                        "Malformed percent-encoding in request path " + request.path() + ".", headers);
            case FOUND:
                return invokeRoute(request, match.route(), match.pathVariables(), headers);
            default:
                throw new IllegalStateException("Unhandled match status " + match.status());
        }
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
