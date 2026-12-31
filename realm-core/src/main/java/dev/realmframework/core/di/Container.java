package dev.realmframework.core.di;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Qualifier;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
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
import java.lang.reflect.Parameter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * The Royal Appointment: constructor injection with singleton and prototype scopes, bean names,
 * a single qualifier, fail-fast circular dependency detection and lifecycle hooks.
 *
 * <p>This container is thread-safe: all mutable container state is guarded by the container
 * monitor. {@link #initialize()} eagerly creates every singleton Guild; lookups via
 * {@link #get(Class)} and {@link #get(String)} require initialization and throw
 * {@link IllegalStateException} before {@code initialize()} has completed. After {@link #close()}
 * lookups throw {@link IllegalStateException}, while {@link #definitions()} and
 * {@link #beanTypes()} remain usable.
 */
public final class Container {

    /**
     * A created singleton bean. {@code instance} is the exposed (possibly proxied) instance used
     * for injection and HTTP routing. {@code real} is the unproxied instance used by framework
     * callbacks (event listeners, calendar jobs) that must run on the real object — matching the
     * convention for lifecycle hooks.
     */
    public record Bean(Class<?> type, Object instance, Object real, boolean intercepted) {
    }

    /**
     * A registered Guild definition.
     *
     * @param qualifier the trimmed class-level {@link Qualifier} value, or {@code null} when the
     *                  annotation is absent or its value is blank
     */
    public record Definition(Class<?> type, String name, Scope scope, String qualifier) {
    }

    private record Created(Object exposed, Object real) {
    }

    private final List<Class<?>> beanTypes;
    private final List<Definition> definitions;
    private final Map<Class<?>, Definition> definitionsByType;
    private final Map<String, Definition> definitionsByName;
    private final Map<Class<?>, Set<Class<?>>> dependencyGraph;
    private final Diagnostics diagnostics;
    private final InterceptionFactory interceptionFactory;
    private final Map<Class<?>, Object> providedBeans;
    private final Map<Class<?>, Object> instances = new LinkedHashMap<>();
    private final Map<Class<?>, Object> realInstances = new LinkedHashMap<>();
    private final Map<Class<?>, Boolean> interceptedFlags = new LinkedHashMap<>();
    private final List<Class<?>> creationOrder = new ArrayList<>();
    private final Map<Class<?>, LifecycleHooks.Plan> hookPlans = new LinkedHashMap<>();
    private final Deque<Class<?>> creationStack = new ArrayDeque<>();
    private final Set<Class<?>> warnedTypes = new HashSet<>();
    private volatile boolean initialized;
    private volatile boolean closed;
    private boolean metadataValidated;

    public Container(Collection<Class<?>> beanClasses, Diagnostics diagnostics,
                     InterceptionFactory interceptionFactory) {
        this(beanClasses, diagnostics, interceptionFactory, Map.of());
    }

    /**
     * Creates a container with framework-provided beans in addition to the scanned Guilds.
     * Provided beans are not definitions: they are excluded from {@link #definitions()},
     * {@link #beanTypes()}, {@link #beans()}, banner counts, lifecycle hooks and interception.
     * They are resolved by exact requested type only (a request for a supertype or interface of
     * a provided bean does not match), {@code @Qualifier} is ignored for them, and a provided
     * bean wins over any Guild candidate for that exact type.
     *
     * @throws IllegalArgumentException if a provided bean is not an instance of its key type
     */
    public Container(Collection<Class<?>> beanClasses, Diagnostics diagnostics,
                     InterceptionFactory interceptionFactory,
                     Map<Class<?>, Object> providedBeans) {
        this.beanTypes = beanClasses.stream()
                .distinct()
                .filter(Container::isConcreteGuild)
                .sorted(Comparator.comparing(Class::getName))
                .toList();
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.interceptionFactory = Objects.requireNonNull(interceptionFactory, "interceptionFactory");
        this.providedBeans = copyProvidedBeans(providedBeans);

        List<Definition> registered = new ArrayList<>();
        Map<Class<?>, Definition> byType = new LinkedHashMap<>();
        Map<String, Definition> byName = new LinkedHashMap<>();
        for (Class<?> beanType : beanTypes) {
            Definition definition = definitionOf(beanType);
            registered.add(definition);
            byType.put(beanType, definition);
            byName.putIfAbsent(definition.name(), definition);
        }
        this.definitions = List.copyOf(registered);
        this.definitionsByType = Collections.unmodifiableMap(byType);
        this.definitionsByName = Collections.unmodifiableMap(byName);
        this.dependencyGraph = computeDependencyGraph();
    }

    /**
     * The direct constructor-injection dependency edges between concrete {@code @Guild} bean types:
     * each bean type maps to the sorted set of concrete Guild types resolved for its constructor
     * parameters. Framework-provided beans and parameters whose type does not resolve to a unique
     * Guild candidate are omitted. Computed at construction, before {@link #initialize()} creates
     * or proxies any beans.
     */
    public Map<Class<?>, Set<Class<?>>> dependencyGraph() {
        return dependencyGraph;
    }

    private Map<Class<?>, Set<Class<?>>> computeDependencyGraph() {
        Map<Class<?>, Set<Class<?>>> graph = new LinkedHashMap<>();
        for (Definition definition : definitions) {
            Set<Class<?>> dependencies = new TreeSet<>(Comparator.comparing(Class::getName));
            Constructor<?>[] constructors = definition.type().getDeclaredConstructors();
            if (constructors.length == 1) {
                for (Parameter parameter : constructors[0].getParameters()) {
                    Class<?> resolved = resolveGraphDependency(parameter);
                    if (resolved != null) {
                        dependencies.add(resolved);
                    }
                }
            }
            graph.put(definition.type(), Collections.unmodifiableSet(dependencies));
        }
        return Collections.unmodifiableMap(graph);
    }

    private Class<?> resolveGraphDependency(Parameter parameter) {
        Class<?> requestedType = parameter.getType();
        // Provided beans are resolved by their exact type and never count as Guild edges.
        if (providedBeans.containsKey(requestedType)) {
            return null;
        }
        String qualifier = qualifierOf(parameter);
        List<Class<?>> candidates = new ArrayList<>();
        for (Definition definition : definitions) {
            if (!requestedType.isAssignableFrom(definition.type())) {
                continue;
            }
            if (qualifier != null && !matchesQualifier(definition, qualifier)) {
                continue;
            }
            candidates.add(definition.type());
        }
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    private static Map<Class<?>, Object> copyProvidedBeans(Map<Class<?>, Object> providedBeans) {
        Objects.requireNonNull(providedBeans, "providedBeans");
        Map<Class<?>, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<Class<?>, Object> entry : providedBeans.entrySet()) {
            Class<?> type = Objects.requireNonNull(entry.getKey(), "provided bean type");
            Object instance = Objects.requireNonNull(entry.getValue(), "provided bean instance");
            if (!type.isInstance(instance)) {
                throw new IllegalArgumentException("Provided bean for " + type.getName()
                        + " is not an instance of that type: " + instance.getClass().getName());
            }
            copy.put(type, instance);
        }
        return Collections.unmodifiableMap(copy);
    }

    /**
     * Initializes the container: validates bean metadata (duplicate bean names fail with
     * {@code REALM-DI-006}, invalid lifecycle hooks with {@code REALM-DI-007}) and eagerly creates
     * every singleton Guild. Idempotent: calling it again after initialization returns immediately.
     * If validation or creation fails, the container is closed (running abdication hooks on
     * already-created singletons) and the failure is rethrown; the closed container cannot be
     * re-initialized.
     */
    public synchronized void initialize() {
        ensureOpen();
        if (initialized) {
            return;
        }
        try {
            ensureMetadataValidated();
            for (Definition definition : definitions) {
                if (definition.scope() == Scope.SINGLETON) {
                    createOrGet(definition);
                }
            }
            initialized = true;
        } catch (RuntimeException | Error e) {
            close();
            throw e;
        }
    }

    /**
     * Closes the container and runs {@code @OnAbdication} hooks on already-created singleton
     * Guilds in reverse creation order. Idempotent; a failing hook is reported as a
     * {@code REALM-DI-009} warning and never escapes {@code close()}.
     */
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (int i = creationOrder.size() - 1; i >= 0; i--) {
            Class<?> beanType = creationOrder.get(i);
            Object realInstance = realInstances.get(beanType);
            LifecycleHooks.Plan plan = hookPlans.get(beanType);
            if (realInstance == null || plan == null) {
                continue;
            }
            LifecycleHooks.runAbdication(beanType, plan, realInstance, diagnostics);
        }
    }

    /**
     * Looks up a bean assignable to {@code type}. Singletons are cached; prototypes are created
     * fresh on every call. Requires {@link #initialize()} to have completed; before initialization
     * or after {@link #close()} this throws {@link IllegalStateException}.
     */
    public synchronized <T> T get(Class<T> type) {
        Objects.requireNonNull(type, "type");
        ensureOpen();
        ensureInitialized();
        ensureMetadataValidated();
        return type.cast(resolve(type, null));
    }

    /**
     * Looks up the bean registered under the exact given name. Singletons are cached; prototypes
     * are created fresh on every call. Requires {@link #initialize()} to have completed; before
     * initialization or after {@link #close()} this throws {@link IllegalStateException}.
     */
    public synchronized Object get(String name) {
        Objects.requireNonNull(name, "name");
        ensureOpen();
        ensureInitialized();
        ensureMetadataValidated();
        Definition definition = definitionsByName.get(name);
        if (definition == null) {
            throw missingNamedBean(name);
        }
        return createOrGet(definition);
    }

    /**
     * Returns the initialized singleton beans in deterministic class-name order. Prototypes are
     * excluded. This inspection method is available without creating any beans.
     */
    public synchronized Collection<Bean> beans() {
        List<Bean> result = new ArrayList<>();
        for (Definition definition : definitions) {
            Class<?> beanType = definition.type();
            Object instance = instances.get(beanType);
            if (instance != null) {
                Object real = realInstances.getOrDefault(beanType, instance);
                result.add(new Bean(beanType, instance, real,
                        Boolean.TRUE.equals(interceptedFlags.get(beanType))));
            }
        }
        return List.copyOf(result);
    }

    public List<Class<?>> beanTypes() {
        return beanTypes;
    }

    /** Returns every registered definition (singletons and prototypes), sorted by class name. */
    public List<Definition> definitions() {
        return definitions;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Container has been closed");
        }
    }

    private void ensureInitialized() {
        if (!initialized) {
            throw new IllegalStateException("Container has not been initialized");
        }
    }

    private synchronized void ensureMetadataValidated() {
        if (metadataValidated) {
            return;
        }
        Map<String, Definition> seenByName = new LinkedHashMap<>();
        for (Definition definition : definitions) {
            Definition previous = seenByName.putIfAbsent(definition.name(), definition);
            if (previous != null) {
                throw duplicateBeanName(previous, definition);
            }
        }
        Map<Class<?>, LifecycleHooks.Plan> plans = new LinkedHashMap<>();
        for (Definition definition : definitions) {
            LifecycleHooks.Plan plan = LifecycleHooks.discover(definition.type());
            LifecycleHooks.validateScope(definition.type(), definition.scope(), plan);
            plans.put(definition.type(), plan);
        }
        hookPlans.clear();
        hookPlans.putAll(plans);
        metadataValidated = true;
    }

    private static Definition definitionOf(Class<?> beanType) {
        Guild guild = beanType.getAnnotation(Guild.class);
        String explicitName = guild.name().trim();
        String name = explicitName.isEmpty() ? defaultName(beanType) : explicitName;
        Qualifier qualifierAnnotation = beanType.getAnnotation(Qualifier.class);
        String qualifier = null;
        if (qualifierAnnotation != null) {
            String trimmed = qualifierAnnotation.value().trim();
            qualifier = trimmed.isEmpty() ? null : trimmed;
        }
        return new Definition(beanType, name, guild.scope(), qualifier);
    }

    private static String defaultName(Class<?> beanType) {
        String simpleName = beanType.getSimpleName();
        if (simpleName.isEmpty()) {
            return simpleName;
        }
        return Character.toLowerCase(simpleName.charAt(0)) + simpleName.substring(1);
    }

    private Object resolve(Class<?> requestedType, String qualifier) {
        // Provided beans match exact requested types only and ignore @Qualifier.
        Object provided = providedBeans.get(requestedType);
        if (provided != null) {
            return provided;
        }
        List<Class<?>> candidates = new ArrayList<>();
        for (Definition definition : definitions) {
            if (!requestedType.isAssignableFrom(definition.type())) {
                continue;
            }
            if (qualifier != null && !matchesQualifier(definition, qualifier)) {
                continue;
            }
            candidates.add(definition.type());
        }
        if (candidates.isEmpty()) {
            throw missingBean(requestedType, qualifier);
        }
        if (candidates.size() > 1) {
            throw ambiguousBean(requestedType, candidates, qualifier);
        }
        return createOrGet(definitionsByType.get(candidates.get(0)));
    }

    private static boolean matchesQualifier(Definition definition, String qualifier) {
        if (definition.qualifier() != null) {
            return definition.qualifier().equals(qualifier);
        }
        return definition.name().equals(qualifier);
    }

    private Object createOrGet(Definition definition) {
        Class<?> beanType = definition.type();
        if (definition.scope() == Scope.SINGLETON) {
            Object existing = instances.get(beanType);
            if (existing != null) {
                return existing;
            }
        }
        if (creationStack.contains(beanType)) {
            throw circularDependency(beanType);
        }
        creationStack.addLast(beanType);
        try {
            Created created = instantiate(definition);
            if (definition.scope() == Scope.SINGLETON) {
                instances.put(beanType, created.exposed());
                realInstances.put(beanType, created.real());
                creationOrder.add(beanType);
            }
            return created.exposed();
        } finally {
            creationStack.removeLast();
        }
    }

    private Created instantiate(Definition definition) {
        Class<?> beanType = definition.type();
        Constructor<?> constructor = selectConstructor(beanType);
        Parameter[] parameters = constructor.getParameters();
        Object[] args = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            args[i] = resolve(parameters[i].getType(), qualifierOf(parameters[i]));
        }

        Object realInstance;
        try {
            constructor.setAccessible(true);
            realInstance = constructor.newInstance(args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof RealmDispute dispute) {
                throw dispute;
            }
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

        LifecycleHooks.Plan plan = hookPlans.get(beanType);
        if (plan != null) {
            LifecycleHooks.runCoronation(beanType, plan, realInstance);
        }
        Object exposed = maybeIntercept(definition, realInstance);
        return new Created(exposed, realInstance);
    }

    private static String qualifierOf(Parameter parameter) {
        Qualifier annotation = parameter.getAnnotation(Qualifier.class);
        if (annotation == null) {
            return null;
        }
        String value = annotation.value().trim();
        return value.isEmpty() ? null : value;
    }

    private Object maybeIntercept(Definition definition, Object realInstance) {
        Class<?> beanType = definition.type();
        if (!interceptionFactory.requiresInterception(beanType)) {
            recordIntercepted(definition, false);
            return realInstance;
        }
        String reason = UnderSiegeInspector.nonInterceptableReason(beanType);
        if (reason != null) {
            if (warnedTypes.add(beanType)) {
                emitSealedDiagnostic(reason);
            }
            recordIntercepted(definition, false);
            return realInstance;
        }
        String displayName = DisplayNames.of(beanType);
        // createChain is framework configuration — let it throw so config errors are visible.
        Interception chain = interceptionFactory.createChain(beanType, displayName);
        // ProxyFactory.wrap is the actual bytecode-generation step — wrap only this in a catch.
        try {
            Object proxy = ProxyFactory.wrap(realInstance, chain);
            recordIntercepted(definition, true);
            return proxy;
        } catch (RuntimeException | LinkageError e) {
            if (warnedTypes.add(beanType)) {
                emitProxyFailedDiagnostic(beanType, e);
            }
            recordIntercepted(definition, false);
            return realInstance;
        }
    }

    private void recordIntercepted(Definition definition, boolean intercepted) {
        // Prototypes never appear in beans(), so only singletons need their flag recorded.
        if (definition.scope() == Scope.SINGLETON) {
            interceptedFlags.put(definition.type(), intercepted);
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

    private RealmDispute missingBean(Class<?> requestedType, String qualifier) {
        Class<?> requester = creationStack.peekLast();
        String requiredBy = requester == null ? "" : " required by " + requester.getName();
        if (qualifier == null) {
            return new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.DI_MISSING_BEAN,
                    Severity.ERROR,
                    "No @Guild bean found for dependency type " + requestedType.getName() + requiredBy + ".",
                    "The King summoned a " + requestedType.getSimpleName()
                            + ", but no Guild answered the call.",
                    "Annotate a concrete implementation of " + requestedType.getSimpleName()
                            + " with @Guild in a scanned package, or provide it as a concrete @Guild dependency."));
        }
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_MISSING_BEAN,
                Severity.ERROR,
                "No @Guild bean found for dependency type " + requestedType.getName()
                        + " with @Qualifier(\"" + qualifier + "\")" + requiredBy + ".",
                "The King summoned a " + requestedType.getSimpleName() + " marked \"" + qualifier
                        + "\", but no Guild answered the call.",
                "Annotate a concrete implementation of " + requestedType.getSimpleName()
                        + " with @Guild and @Qualifier(\"" + qualifier + "\"), or name a Guild \""
                        + qualifier + "\" with @Guild(name = \"" + qualifier + "\")."));
    }

    private RealmDispute missingNamedBean(String name) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_MISSING_BEAN,
                Severity.ERROR,
                "No @Guild bean named " + name + ".",
                "The King called for the Guild named '" + name + "', but no such Guild answered.",
                "Check the @Guild(name = \"...\") declaration or the default decapitalized class name "
                        + "for the Guild you seek in a scanned package."));
    }

    private RealmDispute ambiguousBean(Class<?> requestedType, List<Class<?>> candidates, String qualifier) {
        Class<?> requester = creationStack.peekLast();
        String requiredBy = requester == null ? "" : " (required by " + requester.getName() + ")";
        String names = candidates.stream().map(Class::getName).collect(Collectors.joining(", "));
        String simpleNames = candidates.stream().map(Class::getSimpleName).collect(Collectors.joining(", "));
        if (qualifier == null) {
            return new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.DI_AMBIGUOUS_BEAN,
                    Severity.ERROR,
                    "Multiple @Guild candidates for dependency type " + requestedType.getName() + requiredBy
                            + ": [" + names + "].",
                    "Several Guilds (" + simpleNames + ") claim the office of "
                            + requestedType.getSimpleName() + ", and the King cannot choose between them.",
                    "Keep exactly one @Guild assignable to " + requestedType.getSimpleName()
                            + " in the scanned packages, or mark the constructor parameter with @Qualifier to choose."));
        }
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_AMBIGUOUS_BEAN,
                Severity.ERROR,
                "Multiple @Guild candidates for dependency type " + requestedType.getName()
                        + " with @Qualifier(\"" + qualifier + "\")" + requiredBy + ": [" + names + "].",
                "Several Guilds (" + simpleNames + ") claim the office of "
                        + requestedType.getSimpleName() + " marked \"" + qualifier
                        + "\", and the King cannot choose between them.",
                "Keep exactly one @Guild assignable to " + requestedType.getSimpleName()
                        + " matching qualifier \"" + qualifier + "\" by class @Qualifier or bean name."));
    }

    private RealmDispute duplicateBeanName(Definition first, Definition second) {
        String name = first.name();
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_DUPLICATE_BEAN_NAME,
                Severity.ERROR,
                "Duplicate @Guild bean name '" + name + "' is claimed by both "
                        + first.type().getName() + " and " + second.type().getName() + ".",
                "Two Guilds, " + first.type().getSimpleName() + " and " + second.type().getSimpleName()
                        + ", answer to the name '" + name + "'; the King cannot tell them apart.",
                "Give each Guild a unique @Guild(name = \"...\") so that no two Guilds share the name '"
                        + name + "'."));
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
        return type.isAnnotationPresent(Guild.class)
                && !type.isInterface()
                && !type.isAnnotation()
                && !type.isEnum()
                && !Modifier.isAbstract(modifiers);
    }
}
