package dev.realmframework.core.calamity;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.UnderSiege;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Reads {@link UnderSiege} declarations and tells whether a Guild can be proxied.
 */
public final class UnderSiegeInspector {

    private UnderSiegeInspector() {
    }

    /** True when {@code @UnderSiege} is declared on the class or on any of its methods. */
    public static boolean applies(Class<?> beanClass) {
        if (beanClass.getAnnotation(UnderSiege.class) != null) {
            return true;
        }
        for (Method method : methodsOf(beanClass)) {
            if (method.getAnnotation(UnderSiege.class) != null) {
                return true;
            }
        }
        return false;
    }

    /** True when {@code @UnderSiege} names a calamity active in M0 (only DRAGON_ATTACK). */
    public static boolean hasActiveCalamity(Class<?> beanClass) {
        UnderSiege onClass = beanClass.getAnnotation(UnderSiege.class);
        if (onClass != null && contains(onClass, Calamity.DRAGON_ATTACK)) {
            return true;
        }
        for (Method method : methodsOf(beanClass)) {
            UnderSiege onMethod = method.getAnnotation(UnderSiege.class);
            if (onMethod != null && contains(onMethod, Calamity.DRAGON_ATTACK)) {
                return true;
            }
        }
        return false;
    }

    /** Method-level annotation wins; otherwise the class-level annotation applies. */
    public static Optional<UnderSiege> resolve(Class<?> beanClass, Method method) {
        UnderSiege onMethod = method.getAnnotation(UnderSiege.class);
        if (onMethod != null) {
            return Optional.of(onMethod);
        }
        return Optional.ofNullable(beanClass.getAnnotation(UnderSiege.class));
    }

    public static boolean covers(Class<?> beanClass, Method method, Calamity calamity) {
        return resolve(beanClass, method).map(annotation -> contains(annotation, calamity)).orElse(false);
    }

    /**
     * Returns {@code null} when the Guild can be subclassed and intercepted. Otherwise returns a
     * technical reason suitable for a REALM-CAL-001 diagnostic.
     *
     * <p>ByteBuddy generates a subclass and can only override {@code public}, non-{@code final},
     * non-{@code static} methods. Any other instance method will execute on the proxy shell
     * allocated with {@code Unsafe.allocateInstance}, whose fields are never initialised, producing
     * silent wrong-state bugs. We therefore reject any Guild that has at least one such method.
     */
    public static String nonInterceptableReason(Class<?> beanClass) {
        if (Modifier.isFinal(beanClass.getModifiers())) {
            return "Guild class " + beanClass.getName()
                    + " is final and cannot be subclassed by the King's spies.";
        }
        if (!Modifier.isPublic(beanClass.getModifiers())) {
            return "Guild class " + beanClass.getName()
                    + " is not public and cannot be safely subclassed by the King's spies.";
        }
        if (beanClass.getConstructors().length == 0) {
            return "Guild class " + beanClass.getName()
                    + " has no public constructor and cannot be safely subclassed by the King's spies.";
        }

        // Walk ALL declared instance methods across the hierarchy (not just getMethods()).
        // If any non-static instance method is not (public && !final), ByteBuddy cannot override it
        // and it will execute on the uninitialised proxy shell.
        for (Method method : declaredMethods(beanClass)) {
            if (Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            if (!Modifier.isPublic(method.getModifiers()) || Modifier.isFinal(method.getModifiers())) {
                return "Method " + beanClass.getName() + "#" + method.getName()
                        + "() is not public and overridable; it would execute on an uninitialised proxy shell. "
                        + "Make all instance methods public and non-final, or remove @UnderSiege from the Guild.";
            }
        }
        return null;
    }

    private static boolean contains(UnderSiege annotation, Calamity calamity) {
        for (Calamity candidate : annotation.calamities()) {
            if (candidate == calamity) {
                return true;
            }
        }
        return false;
    }

    /** Public methods (including inherited) plus non-public declared methods, without duplicates. */
    private static Iterable<Method> methodsOf(Class<?> beanClass) {
        Map<String, Method> bySignature = new LinkedHashMap<>();
        for (Method method : beanClass.getMethods()) {
            if (method.getDeclaringClass() != Object.class) {
                bySignature.putIfAbsent(key(method), method);
            }
        }
        for (Method method : declaredMethods(beanClass)) {
            bySignature.putIfAbsent(key(method), method);
        }
        return bySignature.values();
    }

    private static Iterable<Method> declaredMethods(Class<?> beanClass) {
        Map<String, Method> bySignature = new LinkedHashMap<>();
        for (Class<?> current = beanClass; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (!method.isSynthetic() && !method.isBridge()) {
                    bySignature.putIfAbsent(key(method), method);
                }
            }
        }
        return bySignature.values();
    }

    private static String key(Method method) {
        return method.getName() + java.util.Arrays.toString(method.getParameterTypes());
    }
}
