package dev.realmframework.core.http;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Exact-path and {@code {variable}} segment routing. Request paths are split on {@code '/'} as
 * received and each segment is then percent-decoded (UTF-8), so encoded slashes ({@code %2F})
 * stay inside a single segment. Malformed percent-encoding yields {@link MatchStatus#BAD_REQUEST}.
 * Throws a {@link dev.realmframework.core.RealmDispute} with REALM-HTTP-005 on duplicate
 * registrations.
 */
public final class Router {

    public enum MatchStatus {
        FOUND,
        NOT_FOUND,
        METHOD_NOT_ALLOWED,
        BAD_REQUEST
    }

    public record Match(MatchStatus status, Route route, Map<String, String> pathVariables, List<String> allowedMethods) {
    }

    private final List<Route> routes = new ArrayList<>();

    public synchronized void register(Route route) {
        for (Route existing : routes) {
            if (existing.httpMethod() == route.httpMethod()
                    && existing.pathPattern().equals(route.pathPattern())) {
                throw Route.configError("Duplicate @RoyalDecree route: " + route.httpMethod() + " "
                        + route.pathPattern() + " (declared by " + existing.method().getDeclaringClass().getName()
                        + "#" + existing.method().getName() + " and " + route.method().getDeclaringClass().getName()
                        + "#" + route.method().getName() + ").");
            }
        }
        routes.add(route);
    }

    public Match match(String requestMethod, String rawPath) {
        String[] rawSegments = splitRequestPath(rawPath);
        if (rawSegments == null) {
            return new Match(MatchStatus.NOT_FOUND, null, Map.of(), List.of());
        }
        String[] requestSegments = new String[rawSegments.length];
        for (int i = 0; i < rawSegments.length; i++) {
            try {
                requestSegments[i] = percentDecode(rawSegments[i]);
            } catch (IllegalArgumentException e) {
                return new Match(MatchStatus.BAD_REQUEST, null, Map.of(), List.of());
            }
        }
        // Collect all matching routes; prefer those with more literal segments (more specific).
        Set<String> allowedMethods = new LinkedHashSet<>();
        Route bestRoute = null;
        Map<String, String> bestVariables = null;
        int bestLiteralCount = -1;

        for (Route route : routes) {
            Map<String, String> variables = new LinkedHashMap<>();
            if (!route.matches(requestSegments, variables)) {
                continue;
            }
            int literalCount = countLiteralSegments(route);
            allowedMethods.add(route.httpMethod().name());
            if (route.httpMethod().name().equalsIgnoreCase(requestMethod)) {
                if (literalCount > bestLiteralCount) {
                    bestLiteralCount = literalCount;
                    bestRoute = route;
                    bestVariables = variables;
                }
            }
        }
        if (bestRoute != null) {
            return new Match(MatchStatus.FOUND, bestRoute, bestVariables, List.copyOf(allowedMethods));
        }
        if (!allowedMethods.isEmpty()) {
            return new Match(MatchStatus.METHOD_NOT_ALLOWED, null, Map.of(), List.copyOf(allowedMethods));
        }
        return new Match(MatchStatus.NOT_FOUND, null, Map.of(), List.of());
    }

    /** Counts the number of literal (non-variable) segments in a route's path pattern. */
    private static int countLiteralSegments(Route route) {
        int count = 0;
        for (Route.Segment segment : route.segments()) {
            if (!segment.variable()) {
                count++;
            }
        }
        return count;
    }

    /** Returns the raw path segments, or {@code null} when the path is malformed. */
    private static String[] splitRequestPath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty() || rawPath.charAt(0) != '/') {
            return null;
        }
        int query = rawPath.indexOf('?');
        String path = query >= 0 ? rawPath.substring(0, query) : rawPath;
        if (path.equals("/")) {
            return new String[0];
        }
        return path.substring(1).split("/", -1);
    }

    /**
     * Percent-decodes one already-split path segment as UTF-8. Unlike form encoding, {@code '+'}
     * is a literal plus in a path segment, and {@code %2F} decodes to a slash inside the segment
     * because splitting already happened.
     *
     * @throws IllegalArgumentException when a {@code %} escape is malformed
     */
    private static String percentDecode(String segment) {
        if (segment.indexOf('%') < 0) {
            return segment;
        }
        // URLDecoder treats '+' as space (form encoding); protect literal pluses first.
        return URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
