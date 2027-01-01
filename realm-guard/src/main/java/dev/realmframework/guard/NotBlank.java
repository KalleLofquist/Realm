package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires the annotated {@link CharSequence} value, when present and non-null, not to be blank.
 * A {@code null} value is accepted; add {@link Required} to reject {@code null}. Applying this
 * constraint to a non-{@link CharSequence} type fails boot with {@code REALM-GUARD-003}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.METHOD})
public @interface NotBlank {
}
