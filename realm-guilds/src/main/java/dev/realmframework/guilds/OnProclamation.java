package dev.realmframework.guilds;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a singleton Guild method that hears proclamations (events) announced through the
 * {@link TownCrier}.
 *
 * <p><b>Validation:</b> the method must be non-static, declare exactly one parameter (the event
 * type, which must be a reference type) and return {@code void}. Any visibility is allowed, and
 * annotated methods declared anywhere in the Guild's class hierarchy are discovered; an overridden
 * method is registered once using its most-derived declaration. Prototype Guilds may not declare
 * an {@code @OnProclamation} method. Violations fail boot with {@code REALM-EVT-001}.
 *
 * <p><b>Delivery:</b> a listener hears every proclamation whose event is an instance of its
 * parameter type. Listeners are notified in a deterministic order: bean class name, then method
 * name, then parameter type name. A proclamation is delivered to listeners one at a time; a
 * synchronous proclamation stops at the first failure, while an asynchronous proclamation attempts
 * every listener and reports failures as {@code REALM-EVT-002} warnings.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface OnProclamation {
}
