package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a singleton {@code @Guild} method as a Royal Guard: middleware that wraps every matched
 * {@code @RoyalDecree} route. Guards run in ascending {@link #order()} (ties broken by Guild class
 * name, then method name and parameter signature) and receive a {@link GuardContext}.
 *
 * <p>A guard method must be a non-static {@code void} method with exactly one parameter of type
 * {@link GuardContext}; any visibility is allowed. The method runs on the real (unproxied) Guild
 * instance. It may call {@link GuardContext#proceed()} exactly once to run the rest of the chain
 * (and optionally post-process the returned {@link GuardResponse}), or short-circuit with
 * {@link GuardContext#abort(int, String, String)} / {@link dev.realmframework.core.HttpRoyalDispute}.
 * Returning without doing either is a guard misconfiguration ({@code REALM-HTTP-004}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RoyalGuard {

    /**
     * Position in the guard chain; lower values run first (outermost). Ties are resolved
     * deterministically by Guild class name, then method name and parameter signature.
     */
    int order() default 0;
}
