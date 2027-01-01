package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Bounds the length or size of the annotated value: {@link CharSequence} (length),
 * {@link java.util.Collection}, {@link java.util.Map} or arrays (size). Both bounds are inclusive.
 * A {@code null} value is allowed unless {@link Required} is also present. Applying this
 * constraint to an unsupported type, declaring {@code min < 0} or {@code max < min}, or leaving
 * both bounds at their defaults (a bare {@code @Size}) fails boot with {@code REALM-GUARD-003}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.METHOD})
public @interface Size {
    /** Inclusive minimum length/size; must be {@code >= 0}. */
    int min() default 0;

    /** Inclusive maximum length/size; must be {@code >= min}. */
    int max() default Integer.MAX_VALUE;
}
