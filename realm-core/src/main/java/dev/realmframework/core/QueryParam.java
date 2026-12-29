package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds a {@code @RoyalDecree} method parameter to a query string parameter.
 * The value is the query parameter name (required, not blank).
 *
 * <p>Supported types: {@code String}, {@code int}/{@code Integer}, {@code long}/{@code Long},
 * {@code double}/{@code Double}, {@code boolean}/{@code Boolean}, {@code UUID}.
 *
 * <p>Missing query parameters return HTTP 400 ({@code REALM-HTTP-001}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface QueryParam {
    /** The query parameter name. Must not be blank. */
    String value();
}
