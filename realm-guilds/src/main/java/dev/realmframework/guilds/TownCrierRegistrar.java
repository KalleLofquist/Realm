package dev.realmframework.guilds;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Finds {@code @OnProclamation} methods on the container's singleton Guilds and registers them
 * with the {@link TownCrier}.
 */
public final class TownCrierRegistrar {

    private TownCrierRegistrar() {
    }

    /**
     * Registers every {@code @OnProclamation} listener declared by the container's singleton beans
     * with {@code townCrier}, then seals the listener roll.
     *
     * @throws RealmDispute with {@code REALM-EVT-001} if a prototype Guild declares an
     *                      {@code @OnProclamation} method or a listener has an invalid signature
     */
    public static void register(Container container, TownCrier townCrier) {
        Objects.requireNonNull(container, "container");
        Objects.requireNonNull(townCrier, "townCrier");
        rejectPrototypeListeners(container);
        for (Container.Bean bean : container.beans()) {
            Class<?> beanType = bean.type();
            Object instance = bean.instance();
            for (Method method : GuildMethodScan.annotatedMethods(beanType, OnProclamation.class)) {
                validate(beanType, method);
                method.setAccessible(true);
                townCrier.addListener(instance, method, method.getParameterTypes()[0], beanType);
            }
        }
        townCrier.freeze();
    }

    private static void rejectPrototypeListeners(Container container) {
        for (Container.Definition definition : container.definitions()) {
            if (definition.scope() != Scope.PROTOTYPE) {
                continue;
            }
            List<Method> listeners = GuildMethodScan.annotatedMethods(definition.type(),
                    OnProclamation.class);
            if (listeners.isEmpty()) {
                continue;
            }
            String methods = listeners.stream()
                    .map(GuildMethodScan::describe)
                    .collect(Collectors.joining(", "));
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.EVT_INVALID_LISTENER,
                    Severity.ERROR,
                    "Prototype Guild " + definition.type().getName()
                            + " declares @OnProclamation method(s) [" + methods
                            + "]; @OnProclamation listeners require singleton Guilds.",
                    "The Guild of " + DisplayNames.of(definition.type())
                            + " is summoned anew on every occasion and cannot keep a standing ear to the Town Crier.",
                    "Move the @OnProclamation method(s) onto a singleton Guild, or change "
                            + definition.type().getSimpleName()
                            + " to @Guild(scope = Scope.SINGLETON)."));
        }
    }

    private static void validate(Class<?> beanType, Method method) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw invalidListener(beanType, method,
                    "it is static; @OnProclamation methods must be instance methods.");
        }
        if (method.getParameterCount() != 1) {
            throw invalidListener(beanType, method,
                    "it declares " + method.getParameterCount()
                            + " parameter(s); @OnProclamation methods must declare exactly one event parameter.");
        }
        if (method.getReturnType() != void.class) {
            throw invalidListener(beanType, method,
                    "it returns " + method.getReturnType().getTypeName()
                            + "; @OnProclamation methods must return void.");
        }
        if (method.getParameterTypes()[0].isPrimitive()) {
            throw invalidListener(beanType, method,
                    "its parameter type " + method.getParameterTypes()[0].getName()
                            + " is primitive; event parameters must be reference types.");
        }
    }

    private static RealmDispute invalidListener(Class<?> beanType, Method method, String reason) {
        String target = GuildMethodScan.describe(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.EVT_INVALID_LISTENER,
                Severity.ERROR,
                "Invalid @OnProclamation listener " + target + " on Guild " + beanType.getName()
                        + ": " + reason,
                "The Guild of " + DisplayNames.of(beanType)
                        + " cannot hear the Town Crier through " + target
                        + ": the proclamation rite is malformed.",
                "Declare @OnProclamation methods as non-static void methods with exactly one "
                        + "non-primitive event parameter."));
    }
}
