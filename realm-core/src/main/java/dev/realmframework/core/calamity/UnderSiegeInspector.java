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

    /** True when {@code @UnderSiege} names DRAGON_ATTACK (used for banner dragon targets). */
    public static boolean hasActiveCalamity(Class<?> beanClass) {
        return declares(beanClass, Calamity.DRAGON_ATTACK);
    }

    /**
     * True when {@code @UnderSiege} names the given calamity anywhere on the class or any of its
     * method declarations (including inherited methods).
     */
    public static boolean declares(Class<?> beanClass, Calamity calamity) {
        UnderSiege onClass = beanClass.getAnnotation(UnderSiege.class);
        if (onClass != null && contains(onClass, calamity)) {
            return true;
        }
        for (Method method : methodsOf(beanClass)) {
            UnderSiege onMethod = method.getAnnotation(UnderSiege.class);
            if (onMethod != null && contains(onMethod, calamity)) {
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
     * non-{@code static} methods. Package-private/protected and {@code public final} instance
     * methods would execute on the proxy shell allocated with {@code Unsafe.allocateInstance},
     * whose fields are never initialised, producing silent wrong-state bugs, so such methods are
     * rejected.
     *
     * <p>A {@code private} method explicitly annotated with {@link UnderSiege} is rejected because
     * private methods are never overridden and cannot be intercepted at all. Unannotated
     * {@code private} helper methods are allowed: they cannot be called from outside the class
     * and can only run on the real target when reached through an intercepted public entry point.
     * Static methods are ignored and never intercepted.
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
        // Unannotated private helpers are safe: they are only reachable from inside a method body
        // and, when an intercepted public entry point calls them, execute on the real target.
        // A private @UnderSiege method cannot be intercepted, and any other non-static instance
        // method that is not (public && !final) would execute on the uninitialised proxy shell.
        for (Method method : declaredMethods(beanClass)) {
            int modifiers = method.getModifiers();
            if (Modifier.isStatic(modifiers)) {
                continue;
            }
            if (Modifier.isPrivate(modifiers)) {
                if (method.getAnnotation(UnderSiege.class) != null) {
                    return "Method " + beanClass.getName() + "#" + method.getName()
                            + "() is private and cannot be observed by the King's spies. "
                            + "Make it public and non-final, or remove @UnderSiege from it.";
                }
                continue;
            }
            if (!Modifier.isPublic(modifiers) || Modifier.isFinal(modifiers)) {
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
