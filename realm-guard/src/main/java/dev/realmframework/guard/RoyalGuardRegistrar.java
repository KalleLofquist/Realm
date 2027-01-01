package dev.realmframework.guard;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Finds {@link RoyalGuard} methods on the container's singleton Guilds, validates them and builds
 * the frozen {@link GuardRegistry} used by the Royal Court's dispatcher.
 */
public final class RoyalGuardRegistrar {

    private RoyalGuardRegistrar() {
    }

    /**
     * Scans the container's singleton Guilds for {@code @RoyalGuard} methods and returns the frozen
     * guard chain, ordered deterministically by ascending {@code order()}, then Guild class name,
     * then method name and parameter signature.
     *
     * <p>Guards run on the real (unproxied) bean instance.
     *
     * @throws RealmDispute with {@code REALM-GUARD-001} if a prototype Guild declares a
     *                      {@code @RoyalGuard} method or a guard has an invalid signature
     */
    public static GuardRegistry register(Container container) {
        Objects.requireNonNull(container, "container");
        rejectPrototypeGuards(container);
        List<GuardRegistry.RegisteredGuard> registered = new ArrayList<>();
        for (Container.Bean bean : container.beans()) {
            Class<?> beanType = bean.type();
            Object target = bean.real();
            for (Method method : GuardMethodScan.annotatedMethods(beanType, RoyalGuard.class)) {
                validate(beanType, method);
                makeAccessible(beanType, method);
                int order = method.getAnnotation(RoyalGuard.class).order();
                registered.add(new GuardRegistry.RegisteredGuard(beanType, target, method, order));
            }
        }
        registered.sort(Comparator.comparingInt(GuardRegistry.RegisteredGuard::order)
                .thenComparing(guard -> guard.guildType().getName())
                .thenComparing(guard -> guard.method().getName())
                .thenComparing(guard -> Arrays.toString(guard.method().getParameterTypes())));
        return new GuardRegistry(registered);
    }

    private static void rejectPrototypeGuards(Container container) {
        for (Container.Definition definition : container.definitions()) {
            if (definition.scope() != Scope.PROTOTYPE) {
                continue;
            }
            List<Method> guards = GuardMethodScan.annotatedMethods(definition.type(), RoyalGuard.class);
            if (guards.isEmpty()) {
                continue;
            }
            String methods = guards.stream()
                    .map(GuardMethodScan::describe)
                    .collect(Collectors.joining(", "));
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.GUARD_INVALID,
                    Severity.ERROR,
                    "Prototype Guild " + definition.type().getName()
                            + " declares @RoyalGuard method(s) [" + methods
                            + "]; @RoyalGuard middleware requires singleton Guilds.",
                    "The Guild of " + DisplayNames.of(definition.type())
                            + " is summoned anew on every occasion and cannot stand the Royal Guard's "
                            + "watch at the gate.",
                    "Move the @RoyalGuard method(s) onto a singleton Guild, or change "
                            + definition.type().getSimpleName()
                            + " to @Guild(scope = Scope.SINGLETON)."));
        }
    }

    private static void validate(Class<?> beanType, Method method) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw invalidGuard(beanType, method,
                    "it is static; @RoyalGuard methods must be instance methods.");
        }
        if (method.getParameterCount() != 1) {
            throw invalidGuard(beanType, method,
                    "it declares " + method.getParameterCount()
                            + " parameter(s); @RoyalGuard methods must declare exactly one "
                            + "GuardContext parameter.");
        }
        if (method.getParameterTypes()[0] != GuardContext.class) {
            throw invalidGuard(beanType, method,
                    "its parameter type " + method.getParameterTypes()[0].getName()
                            + " is not " + GuardContext.class.getName()
                            + "; @RoyalGuard methods must declare exactly one GuardContext parameter.");
        }
        if (method.getReturnType() != void.class) {
            throw invalidGuard(beanType, method,
                    "it returns " + method.getReturnType().getTypeName()
                            + "; @RoyalGuard methods must return void.");
        }
    }

    private static void makeAccessible(Class<?> beanType, Method method) {
        try {
            method.setAccessible(true);
        } catch (RuntimeException e) {
            throw invalidGuard(beanType, method,
                    "it could not be made accessible: " + e);
        }
    }

    private static RealmDispute invalidGuard(Class<?> beanType, Method method, String reason) {
        String target = GuardMethodScan.describe(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.GUARD_INVALID,
                Severity.ERROR,
                "Invalid @RoyalGuard method " + target + " on Guild " + beanType.getName()
                        + ": " + reason,
                "The Guild of " + DisplayNames.of(beanType)
                        + " cannot stand the Royal Guard's watch through " + target
                        + ": the guard rite is malformed.",
                "Declare @RoyalGuard methods as non-static void methods with exactly one "
                        + "GuardContext parameter."));
    }
}
