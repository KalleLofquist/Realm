package dev.realmframework.core.proxy;

import dev.realmframework.core.Interception;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.implementation.MethodDelegation;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import static net.bytebuddy.matcher.ElementMatchers.isFinal;
import static net.bytebuddy.matcher.ElementMatchers.isPublic;
import static net.bytebuddy.matcher.ElementMatchers.isStatic;
import static net.bytebuddy.matcher.ElementMatchers.isSynthetic;
import static net.bytebuddy.matcher.ElementMatchers.not;

/**
 * Creates ByteBuddy delegate-to-instance subclass proxies for concrete Guild classes.
 *
 * <p>Generated types are stateless and cached per bean class. Instance-specific state lives in a
 * field on the proxy, so a cached type is safe to reuse across realm boots. The proxy shell is
 * allocated without running the Guild constructor again; the real instance was already constructed
 * normally by the container.
 */
public final class ProxyFactory {

    static final String STATE_FIELD = "realm$state";

    private static final ConcurrentMap<Class<?>, Class<?>> TYPE_CACHE = new ConcurrentHashMap<>();

    /** Holder pattern: Unsafe is resolved lazily; a failure is reported through diagnostics. */
    private static final class UnsafeHolder {
        static final Unsafe INSTANCE;
        static final RuntimeException INIT_ERROR;

        static {
            Unsafe unsafe = null;
            RuntimeException error = null;
            try {
                Field field = Unsafe.class.getDeclaredField("theUnsafe");
                field.setAccessible(true);
                unsafe = (Unsafe) field.get(null);
            } catch (ReflectiveOperationException e) {
                error = new IllegalStateException("sun.misc.Unsafe is unavailable; Realm proxies cannot be created.", e);
            }
            INSTANCE = unsafe;
            INIT_ERROR = error;
        }
    }

    private ProxyFactory() {
    }

    /**
     * Wraps {@code target} in a generated subclass whose public, non-final, non-static methods are
     * routed through {@code chain}.
     *
     * @throws IllegalStateException if {@code sun.misc.Unsafe} is unavailable
     */
    public static Object wrap(Object target, Interception chain) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(chain, "chain");
        if (UnsafeHolder.INIT_ERROR != null) {
            throw UnsafeHolder.INIT_ERROR;
        }
        Class<?> targetClass = target.getClass();
        Class<?> proxyType = TYPE_CACHE.computeIfAbsent(targetClass, ProxyFactory::generateType);
        Object proxy = allocate(proxyType);
        installState(proxy, proxyType, new BeanProxyState(target, chain));
        return proxy;
    }

    private static Class<?> generateType(Class<?> beanClass) {
        DynamicType.Unloaded<?> unloaded = new ByteBuddy()
                .subclass(beanClass)
                .defineField(STATE_FIELD, BeanProxyState.class, Modifier.PRIVATE | Modifier.VOLATILE)
                .method(isPublic().and(not(isFinal())).and(not(isStatic())).and(not(isSynthetic())))
                .intercept(MethodDelegation.to(InterceptorBridge.class))
                .make();
        ClassLoader loader = beanClass.getClassLoader();
        if (loader == null) {
            loader = ClassLoader.getSystemClassLoader();
        }
        // WRAPPER needs no module opens and keeps the generated subclass assignable to the bean type.
        return unloaded.load(loader, ClassLoadingStrategy.Default.WRAPPER).getLoaded();
    }

    private static Object allocate(Class<?> proxyType) {
        try {
            return UnsafeHolder.INSTANCE.allocateInstance(proxyType);
        } catch (InstantiationException e) {
            throw new IllegalStateException("Could not allocate Realm proxy " + proxyType.getName(), e);
        }
    }

    private static void installState(Object proxy, Class<?> proxyType, BeanProxyState state) {
        try {
            Field field = proxyType.getDeclaredField(STATE_FIELD);
            field.setAccessible(true);
            field.set(proxy, state);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not attach state to Realm proxy " + proxyType.getName(), e);
        }
    }
}
