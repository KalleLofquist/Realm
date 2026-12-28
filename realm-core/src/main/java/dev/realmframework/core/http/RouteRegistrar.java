package dev.realmframework.core.http;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.Scope;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Turns {@code @RoyalDecree} methods on beans into {@link Route}s.
 */
public final class RouteRegistrar {

    private RouteRegistrar() {
    }

    /**
     * Registers routes from the container's singleton beans, failing fast with
     * {@code REALM-HTTP-005} if any prototype Guild declares a public {@code @RoyalDecree} method.
     */
    public static Router buildRouter(Container container) {
        Objects.requireNonNull(container, "container");
        rejectPrototypeDecrees(container);
        return buildRouter(container.beans());
    }

    /**
     * Builds a router from the given beans. Only public methods are considered (the same methods
     * that route registration can invoke); methods declared by {@code Object} are skipped and
     * duplicate signatures are registered once using the most-derived declaration.
     */
    static Router buildRouter(Collection<Container.Bean> beans) {
        Router router = new Router();
        for (Container.Bean bean : beans) {
            Class<?> beanType = bean.type();
            Object instance = bean.instance();
            for (Method method : publicMethods(beanType)) {
                RoyalDecree decree = method.getAnnotation(RoyalDecree.class);
                if (decree == null) {
                    continue;
                }
                router.register(Route.create(decree.method(), decree.path(), instance, method));
            }
        }
        return router;
    }

    private static void rejectPrototypeDecrees(Container container) {
        for (Container.Definition definition : container.definitions()) {
            if (definition.scope() != Scope.PROTOTYPE) {
                continue;
            }
            List<Method> decrees = decreeMethods(definition.type());
            if (decrees.isEmpty()) {
                continue;
            }
            String methods = decrees.stream()
                    .map(method -> method.getDeclaringClass().getName() + "#" + method.getName() + "()")
                    .collect(Collectors.joining(", "));
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.HTTP_ROUTE_CONFIG,
                    Severity.ERROR,
                    "Prototype Guild " + definition.type().getName()
                            + " declares @RoyalDecree method(s) [" + methods
                            + "]; @RoyalDecree routes require singleton Guilds.",
                    "A Royal Decree was proclaimed by the Guild of " + definition.type().getSimpleName()
                            + ", which does not hold a permanent seat at the Royal Court.",
                    "Move the @RoyalDecree method(s) onto a singleton Guild, or change "
                            + definition.type().getSimpleName()
                            + " to @Guild(scope = Scope.SINGLETON)."));
        }
    }

    private static List<Method> decreeMethods(Class<?> beanType) {
        return publicMethods(beanType).stream()
                .filter(method -> method.isAnnotationPresent(RoyalDecree.class))
                .toList();
    }

    /**
     * Public instance methods relevant to route registration: skips {@code Object} methods and
     * synthetic/bridge methods, deduplicates by signature keeping the most-derived declaration,
     * and sorts deterministically.
     */
    private static List<Method> publicMethods(Class<?> beanType) {
        Map<MethodSignature, Method> bySignature = new LinkedHashMap<>();
        for (Method method : beanType.getMethods()) {
            if (method.getDeclaringClass() == Object.class
                    || method.isSynthetic() || method.isBridge()) {
                continue;
            }
            MethodSignature signature = MethodSignature.of(method);
            Method existing = bySignature.get(signature);
            if (existing == null || isMoreDerived(method, existing)) {
                bySignature.put(signature, method);
            }
        }
        List<Method> result = new ArrayList<>(bySignature.values());
        result.sort(Comparator.comparing(Method::getName)
                .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
        return result;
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
