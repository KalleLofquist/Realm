package dev.realmframework.core.di;

import dev.realmframework.core.Interception;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.calamity.UnderSiegeInspector;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.proxy.ProxyFactory;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * M0 Royal Appointment: constructor injection only, singletons only, eager instantiation in
 * dependency order. Deliberately small; M1 replaces the internals without changing the public
 * annotations.
 */
public final class Container {

    public record Bean(Class<?> type, Object instance, boolean intercepted) {
    }

    private final List<Class<?>> beanTypes;
    private final Diagnostics diagnostics;
    private final InterceptionFactory interceptionFactory;
    private final Map<Class<?>, Object> instances = new LinkedHashMap<>();
    private final Map<Class<?>, Boolean> interceptedFlags = new LinkedHashMap<>();
    private final Deque<Class<?>> creationStack = new ArrayDeque<>();
    private volatile boolean initialized;

    public Container(Collection<Class<?>> beanClasses, Diagnostics diagnostics,
                     InterceptionFactory interceptionFactory) {
        this.beanTypes = beanClasses.stream()
                .distinct()
                .filter(Container::isConcreteGuild)
                .sorted(Comparator.comparing(Class::getName))
                .toList();
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.interceptionFactory = Objects.requireNonNull(interceptionFactory, "interceptionFactory");
    }

    public synchronized void initialize() {
        if (initialized) {
            return;
        }
        for (Class<?> beanType : beanTypes) {
            resolveBean(beanType);
        }
        initialized = true;
    }

    /** Looks up the singleton bean assignable to {@code type}. */
    public <T> T get(Class<T> type) {
        Objects.requireNonNull(type, "type");
        return type.cast(resolve(type));
    }

    public Collection<Bean> beans() {
        List<Bean> result = new ArrayList<>();
        for (Class<?> beanType : beanTypes) {
            Object instance = instances.get(beanType);
            if (instance != null) {
                result.add(new Bean(beanType, instance, Boolean.TRUE.equals(interceptedFlags.get(beanType))));
            }
        }
        return List.copyOf(result);
    }

    public List<Class<?>> beanTypes() {
        return beanTypes;
    }

    private Object resolve(Class<?> requestedType) {
        List<Class<?>> candidates = new ArrayList<>();
        for (Class<?> beanType : beanTypes) {
            if (requestedType.isAssignableFrom(beanType)) {
                candidates.add(beanType);
            }
        }
        if (candidates.isEmpty()) {
            throw missingBean(requestedType);
        }
        if (candidates.size() > 1) {
            throw ambiguousBean(requestedType, candidates);
        }
        return resolveBean(candidates.get(0));
    }

    private Object resolveBean(Class<?> beanType) {
        Object existing = instances.get(beanType);
        if (existing != null) {
            return existing;
        }
        if (creationStack.contains(beanType)) {
            throw circularDependency(beanType);
        }
        creationStack.addLast(beanType);
        try {
            Object instance = instantiate(beanType);
            instances.put(beanType, instance);
            return instance;
        } finally {
            creationStack.removeLast();
        }
    }

    private Object instantiate(Class<?> beanType) {
        Constructor<?> constructor = selectConstructor(beanType);
        Class<?>[] parameterTypes = constructor.getParameterTypes();
        Object[] args = new Object[parameterTypes.length];
        for (int i = 0; i < parameterTypes.length; i++) {
            args[i] = resolve(parameterTypes[i]);
        }

        Object realInstance;
        try {
            constructor.setAccessible(true);
            realInstance = constructor.newInstance(args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.DI_CONSTRUCTION_FAILED,
                    Severity.ERROR,
                    "Constructor of Guild " + beanType.getName() + " threw " + cause,
                    "The Guild of " + beanType.getSimpleName() + " collapsed during its coronation.",
                    "Inspect the constructor of " + beanType.getSimpleName() + " for the underlying failure."), cause);
        } catch (ReflectiveOperationException e) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.DI_CONSTRUCTION_FAILED,
                    Severity.ERROR,
                    "Could not invoke constructor of Guild " + beanType.getName() + ": " + e,
                    "The Guild of " + beanType.getSimpleName() + " could not be summoned.",
                    "Ensure the Guild has a single accessible constructor."), e);
        }

        return maybeIntercept(beanType, realInstance);
    }

    private Object maybeIntercept(Class<?> beanType, Object realInstance) {
        if (!UnderSiegeInspector.applies(beanType)) {
            interceptedFlags.put(beanType, false);
            return realInstance;
        }
        String reason = UnderSiegeInspector.nonInterceptableReason(beanType);
        if (reason != null) {
            emitSealedDiagnostic(reason);
            interceptedFlags.put(beanType, false);
            return realInstance;
        }
        String displayName = DisplayNames.of(beanType);
        // createChain is framework configuration — let it throw so config errors are visible.
        Interception chain = interceptionFactory.createChain(beanType, displayName);
        // ProxyFactory.wrap is the actual bytecode-generation step — wrap only this in a catch.
        try {
            Object proxy = ProxyFactory.wrap(realInstance, chain);
            interceptedFlags.put(beanType, true);
            return proxy;
        } catch (RuntimeException | LinkageError e) {
            emitProxyFailedDiagnostic(beanType, e);
            interceptedFlags.put(beanType, false);
            return realInstance;
        }
    }

    private void emitSealedDiagnostic(String technical) {
        diagnostics.emit(new RealmDiagnostic(
                DiagnosticCodes.CAL_SEALED_GUILD,
                Severity.WARN,
                technical,
                "This Guild is sealed by royal decree and cannot be observed by the King's spies... "
                        + "The realm stands, but no calamity will reach its methods.",
                "Make the Guild class public and non-final with a public constructor, "
                        + "make externally reachable instance methods public and non-final "
                        + "(unannotated private helpers are allowed), or remove @UnderSiege from it. "
                        + "Startup continues without interception for this Guild."));
    }

    private void emitProxyFailedDiagnostic(Class<?> beanType, Throwable cause) {
        diagnostics.emit(new RealmDiagnostic(
                DiagnosticCodes.CAL_PROXY_FAILED,
                Severity.WARN,
                "Proxy generation for " + beanType.getName() + " failed: " + cause,
                "The King's spies could not shadow the Guild of " + beanType.getSimpleName()
                        + ". The realm stands, but no calamity will reach its methods.",
                "Inspect the diagnostic cause. This is an unexpected proxy-generation failure. "
                        + "Startup continues without interception for this Guild."));
    }

    private Constructor<?> selectConstructor(Class<?> beanType) {
        Constructor<?>[] constructors = beanType.getDeclaredConstructors();
        if (constructors.length != 1) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.DI_UNSUPPORTED_CONSTRUCTOR,
                    Severity.ERROR,
                    "Guild " + beanType.getName() + " declares " + constructors.length
                            + " constructors; Royal Appointment requires exactly one constructor for constructor injection.",
                    "The Guild of " + beanType.getSimpleName() + " presented " + constructors.length
                            + " credentials to the King; only one may be sealed.",
                    "Declare exactly one constructor on " + beanType.getSimpleName() + " and pass its dependencies as parameters."));
        }
        return constructors[0];
    }

    private RealmDispute missingBean(Class<?> requestedType) {
        Class<?> requester = creationStack.peekLast();
        String requiredBy = requester == null ? "" : " required by " + requester.getName();
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_MISSING_BEAN,
                Severity.ERROR,
                "No @Guild bean found for dependency type " + requestedType.getName() + requiredBy + ".",
                "The King summoned a " + requestedType.getSimpleName()
                        + ", but no Guild answered the call.",
                "Annotate a concrete implementation of " + requestedType.getSimpleName()
                        + " with @Guild in a scanned package, or provide it as a concrete @Guild dependency."));
    }

    private RealmDispute ambiguousBean(Class<?> requestedType, List<Class<?>> candidates) {
        Class<?> requester = creationStack.peekLast();
        String requiredBy = requester == null ? "" : " (required by " + requester.getName() + ")";
        String names = candidates.stream().map(Class::getName).collect(Collectors.joining(", "));
        String simpleNames = candidates.stream().map(Class::getSimpleName).collect(Collectors.joining(", "));
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_AMBIGUOUS_BEAN,
                Severity.ERROR,
                "Multiple @Guild candidates for dependency type " + requestedType.getName() + requiredBy
                        + ": [" + names + "].",
                "Several Guilds (" + simpleNames + ") claim the office of "
                        + requestedType.getSimpleName() + ", and the King cannot choose between them.",
                "Keep exactly one @Guild assignable to " + requestedType.getSimpleName()
                        + " in the scanned packages. Qualifiers arrive in M1."));
    }

    private RealmDispute circularDependency(Class<?> repeated) {
        List<String> cycle = new ArrayList<>();
        boolean inCycle = false;
        for (Class<?> entry : creationStack) {
            if (entry == repeated) {
                inCycle = true;
            }
            if (inCycle) {
                cycle.add(entry.getSimpleName());
            }
        }
        cycle.add(repeated.getSimpleName());
        String chain = String.join(" -> ", cycle);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_CIRCULAR_DEPENDENCY,
                Severity.ERROR,
                "Circular constructor dependency detected: " + chain + ".",
                "The Royal Appointment chases its own banner: " + chain + ".",
                "Break the cycle by extracting a third Guild or removing one of the constructor dependencies in "
                        + chain + "."));
    }

    private static boolean isConcreteGuild(Class<?> type) {
        int modifiers = type.getModifiers();
        return type.isAnnotationPresent(dev.realmframework.core.Guild.class)
                && !type.isInterface()
                && !type.isAnnotation()
                && !type.isEnum()
                && !Modifier.isAbstract(modifiers);
    }
}
