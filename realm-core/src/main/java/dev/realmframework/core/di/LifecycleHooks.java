package dev.realmframework.core.di;

import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Discovers, validates and invokes {@code @OnCoronation} and {@code @OnAbdication} hooks.
 *
 * <p>Hook methods must be non-static, zero-parameter, {@code void} methods, at most one hook of
 * each kind may be declared directly on a class, and a method may not carry both annotations.
 * Hooks overridden in a class hierarchy are deduplicated: only the most-derived annotated
 * declaration for an overridden hook signature is invoked, so the method runs once. Override
 * detection follows Java rules: both methods must be non-static and non-private, signatures must
 * match, and when the superclass method is package-private both declaring classes must be in the
 * same package. An unannotated override is not a hook declaration of its own; the annotated
 * superclass hook still runs once through virtual dispatch on the subclass instance. An override
 * annotated with the other hook annotation ({@code @OnAbdication} over {@code @OnCoronation}, or
 * vice versa) fails validation with {@code REALM-DI-007}: an overriding hook must keep the same
 * annotation kind.
 */
final class LifecycleHooks {

    record Plan(List<Method> coronations, List<Method> abdications) {
    }

    private record ClassHooks(List<Method> coronations, List<Method> abdications) {
    }

    private LifecycleHooks() {
    }

    /**
     * Walks the class hierarchy up to (but excluding) {@code Object}, validates every annotated
     * hook, deduplicates overridden hooks to their most-derived annotated declaration, and returns
     * the invocation order: superclass coronations first, subclass coronations last; subclass
     * abdications first, superclass abdications last.
     */
    static Plan discover(Class<?> beanType) {
        List<ClassHooks> hierarchy = new ArrayList<>();
        List<Method> moreDerivedHooks = new ArrayList<>();
        for (Class<?> current = beanType; current != null && current != Object.class;
             current = current.getSuperclass()) {
            List<Method> classCoronations = new ArrayList<>();
            List<Method> classAbdications = new ArrayList<>();
            Method[] declared = current.getDeclaredMethods();
            Arrays.sort(declared, Comparator.comparing(Method::getName)
                    .thenComparing(method -> Arrays.toString(method.getParameterTypes())));
            for (Method method : declared) {
                if (method.isSynthetic() || method.isBridge()) {
                    continue;
                }
                boolean coronation = method.isAnnotationPresent(OnCoronation.class);
                boolean abdication = method.isAnnotationPresent(OnAbdication.class);
                if (!coronation && !abdication) {
                    continue;
                }
                if (coronation && abdication) {
                    throw conflictingHook(beanType, method);
                }
                String annotationName = coronation ? "@OnCoronation" : "@OnAbdication";
                validateSignature(beanType, method, annotationName);
                if (coronation) {
                    if (!classCoronations.isEmpty()) {
                        throw duplicateHook(beanType, current, "@OnCoronation",
                                classCoronations.get(0), method);
                    }
                    classCoronations.add(method);
                } else {
                    if (!classAbdications.isEmpty()) {
                        throw duplicateHook(beanType, current, "@OnAbdication",
                                classAbdications.get(0), method);
                    }
                    classAbdications.add(method);
                }
            }

            List<Method> keptCoronations = new ArrayList<>();
            for (Method method : classCoronations) {
                if (!overriddenByMoreDerived(beanType, method, true, moreDerivedHooks)) {
                    keptCoronations.add(method);
                    moreDerivedHooks.add(method);
                }
            }
            List<Method> keptAbdications = new ArrayList<>();
            for (Method method : classAbdications) {
                if (!overriddenByMoreDerived(beanType, method, false, moreDerivedHooks)) {
                    keptAbdications.add(method);
                    moreDerivedHooks.add(method);
                }
            }
            hierarchy.add(new ClassHooks(List.copyOf(keptCoronations), List.copyOf(keptAbdications)));
        }

        List<Method> coronations = new ArrayList<>();
        for (int i = hierarchy.size() - 1; i >= 0; i--) {
            coronations.addAll(hierarchy.get(i).coronations());
        }
        List<Method> abdications = new ArrayList<>();
        for (ClassHooks hooks : hierarchy) {
            abdications.addAll(hooks.abdications());
        }
        return new Plan(List.copyOf(coronations), List.copyOf(abdications));
    }

    private static boolean overriddenByMoreDerived(Class<?> beanType, Method method, boolean coronation,
                                                   List<Method> moreDerivedHooks) {
        boolean suppressed = false;
        for (Method candidate : moreDerivedHooks) {
            if (!overrides(candidate, method)) {
                continue;
            }
            boolean candidateCoronation = candidate.isAnnotationPresent(OnCoronation.class);
            if (candidateCoronation != coronation) {
                throw hookKindMismatch(beanType, method, coronation, candidate, candidateCoronation);
            }
            suppressed = true;
        }
        return suppressed;
    }

    private static boolean overrides(Method sub, Method sup) {
        Class<?> subClass = sub.getDeclaringClass();
        Class<?> supClass = sup.getDeclaringClass();
        if (subClass == supClass || !supClass.isAssignableFrom(subClass)) {
            return false;
        }
        int subModifiers = sub.getModifiers();
        int supModifiers = sup.getModifiers();
        if (Modifier.isStatic(subModifiers) || Modifier.isStatic(supModifiers)) {
            return false;
        }
        if (Modifier.isPrivate(subModifiers) || Modifier.isPrivate(supModifiers)) {
            return false;
        }
        if (!sub.getName().equals(sup.getName())) {
            return false;
        }
        if (!Arrays.equals(sub.getParameterTypes(), sup.getParameterTypes())) {
            return false;
        }
        if (sub.getReturnType() != sup.getReturnType()) {
            return false;
        }
        if (Modifier.isPublic(supModifiers) || Modifier.isProtected(supModifiers)) {
            return true;
        }
        // Package-private superclass method: only a same-package subclass method overrides it.
        return subClass.getPackageName().equals(supClass.getPackageName());
    }

    /** Rejects {@code @OnAbdication} on prototype Guilds, whose instances are not tracked. */
    static void validateScope(Class<?> beanType, Scope scope, Plan plan) {
        if (scope != Scope.PROTOTYPE || plan.abdications().isEmpty()) {
            return;
        }
        Method method = plan.abdications().get(0);
        throw new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK,
                Severity.ERROR,
                "Prototype Guild " + beanType.getName() + " declares @OnAbdication on "
                        + target(method) + "; prototype instances are not automatically destroyed by the container.",
                "The Guild of " + beanType.getSimpleName()
                        + " takes a temporary oath, yet claims the right to an abdication rite; "
                        + "the King cannot promise a farewell to a Guild summoned anew on every occasion.",
                "Remove @OnAbdication from " + beanType.getSimpleName()
                        + ", or change it to @Guild(scope = Scope.SINGLETON) so the container can destroy it."));
    }

    /** Runs coronation hooks on the real instance; throws {@code REALM-DI-008} if one throws. */
    static void runCoronation(Class<?> beanType, Plan plan, Object realInstance) {
        for (Method method : plan.coronations()) {
            try {
                method.invoke(realInstance);
            } catch (Throwable thrown) {
                Throwable cause = thrown instanceof InvocationTargetException invocation
                        && invocation.getCause() != null ? invocation.getCause() : thrown;
                throw coronationFailed(beanType, method, cause);
            }
        }
    }

    /**
     * Runs abdication hooks on the real instance. A throwing hook produces a
     * {@code REALM-DI-009} warning and never interrupts the remaining hooks.
     */
    static void runAbdication(Class<?> beanType, Plan plan, Object realInstance, Diagnostics diagnostics) {
        for (Method method : plan.abdications()) {
            Throwable failure = null;
            try {
                method.invoke(realInstance);
            } catch (Throwable thrown) {
                failure = thrown instanceof InvocationTargetException invocation
                        && invocation.getCause() != null ? invocation.getCause() : thrown;
            }
            if (failure != null) {
                try {
                    diagnostics.emit(abdicationFailed(beanType, method, failure));
                } catch (Throwable ignored) {
                    // close() must not throw; a failing diagnostic stream must not stop destruction.
                }
            }
        }
    }

    private static void validateSignature(Class<?> beanType, Method method, String annotationName) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw invalidHook(beanType, method, annotationName,
                    "it is static; " + annotationName + " methods must be instance methods.");
        }
        if (method.getParameterCount() != 0) {
            throw invalidHook(beanType, method, annotationName,
                    "it declares " + method.getParameterCount() + " parameter(s); " + annotationName
                            + " methods must declare zero parameters.");
        }
        if (method.getReturnType() != void.class) {
            throw invalidHook(beanType, method, annotationName,
                    "it returns " + method.getReturnType().getTypeName() + "; " + annotationName
                            + " methods must return void.");
        }
        try {
            method.setAccessible(true);
        } catch (RuntimeException e) {
            throw invalidHook(beanType, method, annotationName,
                    "it cannot be made accessible (" + e + ").");
        }
    }

    private static RealmDispute invalidHook(Class<?> beanType, Method method, String annotationName,
                                            String reason) {
        String target = target(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK,
                Severity.ERROR,
                "Invalid " + annotationName + " hook " + target + " on Guild " + beanType.getName()
                        + ": " + reason,
                "The rites of the Guild of " + beanType.getSimpleName() + " are broken: " + target
                        + " cannot serve as a royal rite.",
                "Declare at most one @OnCoronation and one @OnAbdication method per class, each a "
                        + "non-static void method with no parameters."));
    }

    private static RealmDispute conflictingHook(Class<?> beanType, Method method) {
        String target = target(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK,
                Severity.ERROR,
                "Invalid @OnCoronation/@OnAbdication hook " + target + " on Guild "
                        + beanType.getName()
                        + ": it is annotated with both @OnCoronation and @OnAbdication; "
                        + "a method may serve only one rite.",
                "The Guild of " + beanType.getSimpleName() + " named " + target
                        + " for both its coronation and its abdication, but no single rite may serve twice.",
                "Annotate each hook method with only one of @OnCoronation or @OnAbdication."));
    }

    private static RealmDispute hookKindMismatch(Class<?> beanType, Method superHook, boolean superIsCoronation,
                                                 Method overridingHook, boolean overridingIsCoronation) {
        String superAnnotation = superIsCoronation ? "@OnCoronation" : "@OnAbdication";
        String overridingAnnotation = overridingIsCoronation ? "@OnCoronation" : "@OnAbdication";
        String superTarget = target(superHook);
        String overridingTarget = target(overridingHook);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK,
                Severity.ERROR,
                "Invalid lifecycle hook override on Guild " + beanType.getName() + ": superclass hook "
                        + superTarget + " annotated " + superAnnotation + " is overridden by "
                        + overridingTarget + " annotated " + overridingAnnotation + "; an overriding hook "
                        + "must keep the same annotation kind (" + superAnnotation + ").",
                "The Guild of " + beanType.getSimpleName() + " tried to turn the " + superAnnotation
                        + " rite of " + superTarget + " into " + overridingAnnotation + " through "
                        + overridingTarget + ", but a rite cannot change its nature halfway down the line.",
                "Annotate the override " + overridingTarget + " with " + superAnnotation
                        + " to keep the same hook annotation kind, or remove or rename "
                        + overridingHook.getName() + " so it no longer overrides the superclass "
                        + superAnnotation + " hook."));
    }

    private static RealmDispute duplicateHook(Class<?> beanType, Class<?> declaringClass,
                                              String annotationName, Method first, Method second) {
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_INVALID_LIFECYCLE_HOOK,
                Severity.ERROR,
                "Invalid " + annotationName + " declaration on Guild " + beanType.getName()
                        + ": more than one hook is declared directly on " + declaringClass.getName()
                        + " (" + target(first) + " and " + target(second) + "). At most one "
                        + annotationName + " method is allowed per class.",
                "The Guild of " + beanType.getSimpleName() + " was given two " + annotationName
                        + " rites on " + declaringClass.getSimpleName()
                        + ", and the King cannot tell which one to perform.",
                "Keep exactly one " + annotationName + " method directly on "
                        + declaringClass.getSimpleName() + " and remove the other."));
    }

    private static RealmDispute coronationFailed(Class<?> beanType, Method method, Throwable cause) {
        String target = target(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.DI_CORONATION_FAILED,
                Severity.ERROR,
                "@OnCoronation hook " + target + " on Guild " + beanType.getName() + " threw "
                        + cause + ".",
                "The Guild of " + beanType.getSimpleName()
                        + " stumbled during its coronation and could not take the royal oath.",
                "Inspect " + target + " on " + beanType.getSimpleName()
                        + " and the underlying cause, then fix the Guild before founding the realm again."),
                cause);
    }

    private static RealmDiagnostic abdicationFailed(Class<?> beanType, Method method, Throwable cause) {
        String target = target(method);
        return new RealmDiagnostic(
                DiagnosticCodes.DI_ABDICATION_FAILED,
                Severity.WARN,
                "@OnAbdication hook " + target + " on Guild " + beanType.getName() + " threw "
                        + cause + ".",
                "The Guild of " + beanType.getSimpleName()
                        + " stumbled while laying down its office, but the realm stands.",
                "Inspect " + target + " on " + beanType.getSimpleName()
                        + " and the underlying cause; the remaining Guilds were still dismissed.");
    }

    private static String target(Method method) {
        return method.getDeclaringClass().getName() + "#" + method.getName() + "()";
    }
}
