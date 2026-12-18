package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the application entry point of a Realm.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Kingdom {

    /** Optional name of the kingdom. */
    String name() default "";

    /** Packages to scan. When empty, the package of the annotated class is scanned. */
    String[] scan() default {};
}
