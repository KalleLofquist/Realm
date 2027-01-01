package dev.realmframework.core.http;

import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.QueryParam;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.guard.ValidationPlan;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A single {@code @RoyalDecree} route: parsed path pattern, bound method, and parameter plan.
 */
public final class Route {

    public record Segment(boolean variable, String value) {
    }

    /** Binding for a {@code @QueryParam}-annotated method parameter. */
    public record QueryParamBinding(String name, int paramIndex, Class<?> type) {
    }

    private final HttpMethod httpMethod;
    private final String pathPattern;
    private final List<Segment> segments;
    private final List<String> variableNames;
    /** Actual parameter indices (into the full parameter array) for each path variable, in order. */
    private final List<Integer> pathVariableIndices;
    private final Object beanInstance;
    private final Method method;
    private final Class<?>[] parameterTypes;
    private final int bodyParamIndex;
    private final List<QueryParamBinding> queryParamBindings;
    private final ValidationPlan validationPlan;

    private Route(HttpMethod httpMethod, String pathPattern, List<Segment> segments,
                  List<String> variableNames, List<Integer> pathVariableIndices,
                  Object beanInstance, Method method,
                  Class<?>[] parameterTypes, int bodyParamIndex,
                  List<QueryParamBinding> queryParamBindings,
                  ValidationPlan validationPlan) {
        this.httpMethod = httpMethod;
        this.pathPattern = pathPattern;
        this.segments = segments;
        this.variableNames = variableNames;
        this.pathVariableIndices = pathVariableIndices;
        this.beanInstance = beanInstance;
        this.method = method;
        this.parameterTypes = parameterTypes;
        this.bodyParamIndex = bodyParamIndex;
        this.queryParamBindings = queryParamBindings;
        this.validationPlan = validationPlan;
    }

    public static Route create(HttpMethod httpMethod, String path, Object beanInstance, Method method) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                    + method.getName() + "() must not be static.");
        }
        List<Segment> segments = parsePattern(path, method);
        List<String> variableNames = new ArrayList<>();
        for (Segment segment : segments) {
            if (segment.variable()) {
                variableNames.add(segment.value());
            }
        }

        Parameter[] parameters = method.getParameters();
        Class<?>[] parameterTypes = method.getParameterTypes();
        int pathParamCount = variableNames.size();

        // Separate query params from positional (path/body) params
        List<QueryParamBinding> queryParamBindings = new ArrayList<>();
        List<Integer> positionalIndices = new ArrayList<>();
        Set<String> seenQueryNames = new HashSet<>();

        for (int i = 0; i < parameters.length; i++) {
            QueryParam qp = parameters[i].getAnnotation(QueryParam.class);
            if (qp != null) {
                String name = qp.value();
                if (name == null || name.isBlank()) {
                    throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                            + method.getName() + "(): @QueryParam on parameter " + i
                            + " has a blank name. Provide a non-blank query parameter name.");
                }
                if (!seenQueryNames.add(name)) {
                    throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                            + method.getName() + "() declares duplicate @QueryParam name '" + name + "'.");
                }
                if (!isSupportedPathType(parameterTypes[i])) {
                    throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                            + method.getName() + "() uses unsupported @QueryParam type "
                            + parameterTypes[i].getName() + " for query param '" + name
                            + "'. Supported: String, int/Integer, long/Long, double/Double, boolean/Boolean, UUID.");
                }
                queryParamBindings.add(new QueryParamBinding(name, i, parameterTypes[i]));
            } else {
                positionalIndices.add(i);
            }
        }

        // Validate positional (non-query) parameters against path variables + optional body
        int positionalCount = positionalIndices.size();
        int bodyParamIndex = -1;
        boolean bodyCapable = httpMethod == HttpMethod.POST || httpMethod == HttpMethod.PUT;

        if (bodyCapable) {
            if (positionalCount == pathParamCount + 1) {
                bodyParamIndex = positionalIndices.get(pathParamCount);
            } else if (positionalCount != pathParamCount) {
                throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                        + method.getName() + "() declares " + positionalCount
                        + " non-@QueryParam parameter(s), but path '"
                        + path + "' has " + pathParamCount + " variable(s) and " + httpMethod
                        + " may bind at most one JSON body parameter.");
            }
        } else if (positionalCount != pathParamCount) {
            throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                    + method.getName() + "() declares " + positionalCount
                    + " non-@QueryParam parameter(s), but path '"
                    + path + "' has " + pathParamCount + " variable(s) and " + httpMethod
                    + " does not bind a request body.");
        }

        // Validate path parameter types (first pathParamCount positional params)
        for (int i = 0; i < pathParamCount; i++) {
            int idx = positionalIndices.get(i);
            if (!isSupportedPathType(parameterTypes[idx])) {
                throw configError("@RoyalDecree method " + method.getDeclaringClass().getName() + "#"
                        + method.getName() + "() uses unsupported path parameter type "
                        + parameterTypes[idx].getName() + " for variable '{" + variableNames.get(i)
                        + "}'. Supported: String, int/Integer, long/Long, double/Double, boolean/Boolean, UUID.");
            }
        }

        try {
            method.setAccessible(true);
        } catch (RuntimeException ignored) {
            // Public methods on public classes do not need it.
        }
        // The first pathParamCount positional indices map one-to-one with variableNames.
        List<Integer> pathVariableIndices = List.copyOf(positionalIndices.subList(0, pathParamCount));
        ValidationPlan validationPlan = ValidationPlan.compile(method,
                validationLabels(parameters, variableNames, pathVariableIndices, queryParamBindings,
                        bodyParamIndex));
        return new Route(httpMethod, path, List.copyOf(segments), List.copyOf(variableNames),
                pathVariableIndices, beanInstance, method, parameterTypes, bodyParamIndex,
                List.copyOf(queryParamBindings), validationPlan);
    }

    private static List<String> validationLabels(Parameter[] parameters, List<String> variableNames,
                                                 List<Integer> pathVariableIndices,
                                                 List<QueryParamBinding> queryParamBindings,
                                                 int bodyParamIndex) {
        String[] labels = new String[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            labels[i] = "parameter '" + parameters[i].getName() + "'";
        }
        for (int i = 0; i < variableNames.size(); i++) {
            labels[pathVariableIndices.get(i)] = "path variable '" + variableNames.get(i) + "'";
        }
        for (QueryParamBinding binding : queryParamBindings) {
            labels[binding.paramIndex()] = "query parameter '" + binding.name() + "'";
        }
        if (bodyParamIndex >= 0) {
            labels[bodyParamIndex] = "request body";
        }
        return List.of(labels);
    }

    public HttpMethod httpMethod() {
        return httpMethod;
    }

    public String pathPattern() {
        return pathPattern;
    }

    public Object beanInstance() {
        return beanInstance;
    }

    public Method method() {
        return method;
    }

    public Class<?>[] parameterTypes() {
        return parameterTypes;
    }

    public List<String> variableNames() {
        return variableNames;
    }

    /** The actual parameter indices (into the full parameter array) for each path variable, in declaration order. */
    public List<Integer> pathVariableIndices() {
        return pathVariableIndices;
    }

    List<Segment> segments() {
        return segments;
    }

    public int bodyParamIndex() {
        return bodyParamIndex;
    }

    public List<QueryParamBinding> queryParamBindings() {
        return queryParamBindings;
    }

    /** The compiled request validation plan for this route's parameters and JSON body. */
    public ValidationPlan validationPlan() {
        return validationPlan;
    }

    /**
     * Validates bound route arguments against the compiled constraint plan, returning all
     * violations in deterministic order (empty when valid).
     */
    public List<String> validateArguments(Object[] arguments) {
        return validationPlan.validate(arguments);
    }

    boolean matches(String[] requestSegments, Map<String, String> outVariables) {
        if (requestSegments.length != segments.size()) {
            return false;
        }
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            String value = requestSegments[i];
            if (segment.variable()) {
                if (value.isEmpty()) {
                    return false;
                }
                outVariables.put(segment.value(), value);
            } else if (!segment.value().equals(value)) {
                return false;
            }
        }
        return true;
    }

    static boolean isSupportedPathType(Class<?> type) {
        return type == String.class
                || type == int.class || type == Integer.class
                || type == long.class || type == Long.class
                || type == double.class || type == Double.class
                || type == boolean.class || type == Boolean.class
                || type == UUID.class;
    }

    static Object convertPathValue(String raw, Class<?> type, String variableName) {
        if (type == String.class) {
            return raw;
        }
        try {
            if (type == int.class || type == Integer.class) {
                return Integer.parseInt(raw);
            }
            if (type == long.class || type == Long.class) {
                return Long.parseLong(raw);
            }
            if (type == double.class || type == Double.class) {
                return Double.parseDouble(raw);
            }
            if (type == boolean.class || type == Boolean.class) {
                if ("true".equalsIgnoreCase(raw)) {
                    return Boolean.TRUE;
                }
                if ("false".equalsIgnoreCase(raw)) {
                    return Boolean.FALSE;
                }
                throw new IllegalArgumentException("expected 'true' or 'false'");
            }
            if (type == UUID.class) {
                return UUID.fromString(raw);
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cannot convert '" + raw + "' to " + type.getSimpleName()
                    + ": " + e.getMessage(), e);
        }
        throw new IllegalArgumentException("unsupported path parameter type " + type.getName());
    }

    static RealmDispute configError(String technical) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.HTTP_ROUTE_CONFIG,
                Severity.ERROR,
                technical,
                "A Royal Decree was written in a form the Royal Court cannot proclaim.",
                "Fix the @RoyalDecree declaration (path syntax, parameter count, or parameter types) and start again."));
    }

    private static List<Segment> parsePattern(String path, Method method) {
        String owner = method.getDeclaringClass().getName() + "#" + method.getName() + "()";
        if (path == null || path.isEmpty() || path.charAt(0) != '/') {
            throw configError("@RoyalDecree on " + owner + " has invalid path '" + path
                    + "': the path must start with '/'.");
        }
        List<Segment> result = new ArrayList<>();
        if (path.equals("/")) {
            return result;
        }
        String[] parts = path.substring(1).split("/", -1);
        Set<String> seenVariables = new HashSet<>();
        for (String part : parts) {
            if (part.isEmpty()) {
                throw configError("@RoyalDecree on " + owner + " has invalid path '" + path
                        + "': empty path segments are not allowed.");
            }
            if (part.indexOf('{') >= 0 || part.indexOf('}') >= 0) {
                if (!part.startsWith("{") || !part.endsWith("}") || part.length() <= 2) {
                    throw configError("@RoyalDecree on " + owner + " has invalid path segment '" + part
                            + "' in '" + path + "': variables must occupy a whole segment like '{id}'.");
                }
                String name = part.substring(1, part.length() - 1);
                if (!name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                    throw configError("@RoyalDecree on " + owner + " has invalid path variable name '{" + name
                            + "}' in '" + path + "'.");
                }
                if (!seenVariables.add(name)) {
                    throw configError("@RoyalDecree on " + owner + " repeats path variable '{" + name
                            + "}' in '" + path + "'.");
                }
                result.add(new Segment(true, name));
            } else {
                result.add(new Segment(false, part));
            }
        }
        return result;
    }
}
