package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Exposes a method on a Guild as an HTTP route.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RoyalDecree {

    /** Route path, e.g. {@code /treasury/{id}}. */
    String path();

    /** HTTP method. */
    HttpMethod method() default HttpMethod.GET;
}
