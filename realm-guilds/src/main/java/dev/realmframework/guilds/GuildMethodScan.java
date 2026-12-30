package dev.realmframework.guilds;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Shared reflection helpers for discovering annotated Guild methods (proclamation listeners,
 * calendar jobs) across a class hierarchy.
 */
final class GuildMethodScan {

    private GuildMethodScan() {
    }

    /**
     * Returns every non-synthetic, non-bridge method carrying {@code annotation} anywhere in the
     * class hierarchy up to (but excluding) {@code Object}. Methods overridden down the hierarchy
     * are deduplicated by signature (name and parameter types), keeping the most-derived
     * declaration. The result is sorted deterministically by declaring class name, method name and
     * parameter type names.
     */
    static List<Method> annotatedMethods(Class<?> beanType, Class<? extends Annotation> annotation) {
        Map<MethodSignature, Method> bySignature = new LinkedHashMap<>();
        for (Class<?> current = beanType; current != null && current != Object.class;
             current = current.getSuperclass()) {
            Method[] declared = current.getDeclaredMethods();
            Arrays.sort(declared, Comparator.comparing(Method::getName)
                    .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
            for (Method method : declared) {
                if (method.isSynthetic() || method.isBridge()
                        || !method.isAnnotationPresent(annotation)) {
                    continue;
                }
                MethodSignature signature = MethodSignature.of(method);
                Method existing = bySignature.get(signature);
                if (existing == null || isMoreDerived(method, existing)) {
                    bySignature.put(signature, method);
                }
            }
        }
        List<Method> result = new ArrayList<>(bySignature.values());
        result.sort(Comparator.comparing((Method method) -> method.getDeclaringClass().getName())
                .thenComparing(Method::getName)
                .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
        return List.copyOf(result);
    }

    /** Renders a method as {@code declaring.Class#name(param.Type, ...)} for diagnostics. */
    static String describe(Method method) {
        String parameters = Arrays.stream(method.getParameterTypes())
                .map(Class::getName)
                .collect(Collectors.joining(", "));
        return method.getDeclaringClass().getName() + "#" + method.getName() + "(" + parameters + ")";
    }

    private static boolean isMoreDerived(Method candidate, Method existing) {
        Class<?> candidateClass = candidate.getDeclaringClass();
        Class<?> existingClass = existing.getDeclaringClass();
        if (candidateClass == existingClass) {
            return false;
        }
        if (existingClass.isAssignableFrom(candidateClass)) {
            return true;
        }
        if (candidateClass.isAssignableFrom(existingClass)) {
            return false;
        }
        return candidateClass.getName().compareTo(existingClass.getName()) < 0;
    }

    private record MethodSignature(String name, List<Class<?>> parameterTypes) {

        static MethodSignature of(Method method) {
            return new MethodSignature(method.getName(), List.of(method.getParameterTypes()));
        }
    }
}
