package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires the annotated numeric value to be at least {@link #value()}. Supports primitive and
 * wrapper integral/floating types, {@link java.math.BigDecimal}, {@link java.math.BigInteger} and
 * other {@link Number} types. A {@code null} value is allowed unless {@link Required} is also
 * present. Applying this constraint to a non-numeric type fails boot with
 * {@code REALM-GUARD-003}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.METHOD})
public @interface Min {
    /** Inclusive lower bound. */
    long value();
}
