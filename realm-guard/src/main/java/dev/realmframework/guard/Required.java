package dev.realmframework.guard;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires the annotated route parameter, record component, field or getter value to be non-null.
 *
 * <p>Null nested objects and null scalar values are otherwise skipped by other constraints
 * ({@code @NotBlank}, {@code @Min}, {@code @Max}, {@code @Size}); combine with {@link Required} to
 * forbid null explicitly.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.METHOD})
public @interface Required {
}
