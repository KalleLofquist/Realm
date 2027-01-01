package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires the annotated {@link CharSequence} value to be non-null and not blank. A {@code null}
 * value is allowed unless {@link Required} is also present. Applying this constraint to a
 * non-{@link CharSequence} type fails boot with {@code REALM-GUARD-003}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.METHOD})
public @interface NotBlank {
}
