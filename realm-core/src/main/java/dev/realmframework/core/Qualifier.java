package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Distinguishes between multiple {@link Guild} candidates for the same dependency type.
 *
 * <p>On a Guild class the qualifier does not rename the bean: the bean name remains
 * {@code @Guild(name = ...)} or the default decapitalized class name. When matching a
 * constructor-parameter qualifier, a Guild's class-level qualifier takes precedence over its bean
 * name; only when the class has no qualifier (absent or blank) does matching fall back to the
 * bean name.
 *
 * <p>Values on both the class and the parameter are trimmed when compared. A blank value means
 * absent: on a class it falls back to bean-name matching, and on a parameter it means unqualified
 * resolution.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.PARAMETER})
public @interface Qualifier {

    /** The qualifier value; trimmed when compared, with a blank value meaning absent. */
    String value();
}
