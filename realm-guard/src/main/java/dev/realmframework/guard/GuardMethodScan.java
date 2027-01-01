package dev.realmframework.guard;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Shared reflection helpers for discovering annotated Guild methods ({@link RoyalGuard}) across a
 * class hierarchy. Mirrors the hierarchy and Java override rules used by the Royal Court and the
 * realm-guilds method scan without depending on either module.
 */
final class GuardMethodScan {

    private GuardMethodScan() {
    }

    /**
     * Returns every non-synthetic, non-bridge method carrying {@code annotation} anywhere in the
     * class hierarchy up to (but excluding) {@code Object}. A superclass method is suppressed only
     * when it is genuinely overridden by a more-derived annotated method (same name and parameter
     * types, non-private, accessible from the subclass package); independent private or
     * cross-package package-private annotated methods are kept as separate entries. The result is
     * sorted deterministically by declaring class name, method name and parameter type names.
     */
    static List<Method> annotatedMethods(Class<?> beanType, Class<? extends Annotation> annotation) {
        List<Method> collected = new ArrayList<>();
        for (Class<?> current = beanType; current != null && current != Object.class;
             current = current.getSuperclass()) {
            Method[] declared = current.getDeclaredMethods();
            Arrays.sort(declared, Comparator.comparing(Method::getName)
                    .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
            for (Method candidate : declared) {
                if (candidate.isSynthetic() || candidate.isBridge()
                        || !candidate.isAnnotationPresent(annotation)) {
                    continue;
                }
                // Keep the candidate unless an already-collected method truly overrides it.
                boolean overridden = false;
                for (Method already : collected) {
                    if (overrides(already, candidate)) {
                        overridden = true;
                        break;
                    }
                }
                if (!overridden) {
                    collected.add(candidate);
                }
            }
        }
        collected.sort(Comparator.comparing((Method method) -> method.getDeclaringClass().getName())
                .thenComparing(Method::getName)
                .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
        return List.copyOf(collected);
    }

    /**
     * Returns {@code true} when {@code sub} overrides {@code sup} according to Java's rules:
     * same name and parameter types, the sub method is not private, the sup method is not private
     * and not static, and package-private visibility is only valid within the same package.
     */
    private static boolean overrides(Method sub, Method sup) {
        if (!sub.getName().equals(sup.getName())) {
            return false;
        }
        if (!Arrays.equals(sub.getParameterTypes(), sup.getParameterTypes())) {
            return false;
        }
        // Private methods never participate in overriding.
        int subMod = sub.getModifiers();
        int supMod = sup.getModifiers();
        if (Modifier.isPrivate(subMod) || Modifier.isPrivate(supMod)) {
            return false;
        }
        // Static methods shadow, not override.
        if (Modifier.isStatic(subMod) || Modifier.isStatic(supMod)) {
            return false;
        }
        // Package-private overriding only works within the same package.
        boolean supPackagePrivate = !Modifier.isPublic(supMod) && !Modifier.isProtected(supMod);
        if (supPackagePrivate) {
            return sub.getDeclaringClass().getPackageName()
                    .equals(sup.getDeclaringClass().getPackageName());
        }
        return true;
    }

    /** Renders a method as {@code declaring.Class#name(param.Type, ...)} for diagnostics. */
    static String describe(Method method) {
        String parameters = Arrays.stream(method.getParameterTypes())
                .map(Class::getName)
                .collect(Collectors.joining(", "));
        return method.getDeclaringClass().getName() + "#" + method.getName() + "(" + parameters + ")";
    }
}
