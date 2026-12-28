package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method that runs on a singleton Guild's real (unproxied) instance when the realm closes,
 * or when boot fails after the instance was created.
 *
 * <p><b>Validation:</b> the method must be non-static, declare zero parameters and return
 * {@code void}. At most one {@code @OnAbdication} method may be declared directly on a class, and
 * a method may not carry both {@code @OnCoronation} and {@code @OnAbdication}. Overriding a
 * superclass hook with a method annotated with {@code @OnCoronation} fails with
 * {@code REALM-DI-007}. Violations fail boot with {@code REALM-DI-007}. Prototype Guilds may not
 * declare {@code @OnAbdication} (also {@code REALM-DI-007}) because the container does not track
 * them for destruction.
 *
 * <p><b>Invocation:</b> hooks run on already-created singletons in reverse creation order,
 * including during boot-failure cleanup; subclass abdications run before superclass abdications.
 * If a subclass hook overrides an annotated superclass hook, only the most-derived annotated
 * declaration is invoked, so the method runs once; an override annotated with the other hook
 * annotation is rejected (see above). As with any Java method, an unannotated override still
 * receives virtual dispatch when the superclass hook is invoked on the subclass instance. A
 * throwing hook emits WARN {@code REALM-DI-009}, does not stop the remaining hooks, and
 * {@link RealmHandle#close()} never throws because of it. Because {@code @OnAbdication} applies
 * only to singletons, a throwing hook surfaces at close (or boot-failure cleanup).
 *
 * <p><b>Besieged Guilds:</b> on a {@code @UnderSiege} Guild the hook must be {@code private} or
 * {@code public} non-final. A package-private or protected hook makes the Guild non-proxyable,
 * leaving it unwrapped with warning {@code REALM-CAL-001}.
 *
 * @see OnCoronation
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface OnAbdication {
}
