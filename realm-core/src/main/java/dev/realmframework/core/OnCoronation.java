package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method that runs on a Guild's real (unproxied) instance immediately after construction
 * and dependency injection, before any proxy wraps it.
 *
 * <p><b>Validation:</b> the method must be non-static, declare zero parameters and return
 * {@code void}. At most one {@code @OnCoronation} method may be declared directly on a class, and
 * a method may not carry both {@code @OnCoronation} and {@code @OnAbdication}. Overriding a
 * superclass hook with a method annotated with {@code @OnAbdication} fails with
 * {@code REALM-DI-007}. Violations fail boot with {@code REALM-DI-007}.
 *
 * <p><b>Invocation:</b> hooks run once per created instance (once per lookup for prototype
 * Guilds). Superclass coronations run before subclass coronations. If a subclass hook overrides an
 * annotated superclass hook, only the most-derived annotated declaration is invoked, so the method
 * runs once; an override annotated with the other hook annotation is rejected (see above). As with
 * any Java method, an unannotated override still receives virtual dispatch when the superclass
 * hook is invoked on the subclass instance. A throwing coronation on a singleton created during
 * boot fails boot with {@code REALM-DI-008}, after the container has already abdicated the
 * singletons created so far; on a prototype it fails that lookup with {@code REALM-DI-008}
 * without boot cleanup.
 *
 * <p><b>Besieged Guilds:</b> on a {@code @UnderSiege} Guild the hook must be {@code private} or
 * {@code public} non-final. A package-private or protected hook makes the Guild non-proxyable,
 * leaving it unwrapped with warning {@code REALM-CAL-001}.
 *
 * @see OnAbdication
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface OnCoronation {
}
