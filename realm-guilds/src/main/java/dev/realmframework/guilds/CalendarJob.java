package dev.realmframework.guilds;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a singleton Guild method to be run by the {@link RoyalCalendar}.
 *
 * <p><b>Validation:</b> the method must be non-static, declare zero parameters and return
 * {@code void}. Any visibility is allowed, and annotated methods declared anywhere in the Guild's
 * class hierarchy are discovered; an overridden method is registered once using its most-derived
 * declaration. Exactly one of {@code fixedRateMillis} or {@code fixedDelayMillis} must be greater
 * than zero, and {@code initialDelayMillis} must not be negative. Prototype Guilds may not declare
 * a {@code @CalendarJob} method. Violations fail boot with {@code REALM-JOB-001}.
 *
 * <p><b>Invocation:</b> jobs start when the realm starts the Royal Calendar and stop when it closes.
 * A job that throws is reported as a {@code REALM-JOB-002} warning and does not cancel its
 * schedule.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface CalendarJob {

    /**
     * Fixed-rate interval in milliseconds: the job is invoked every interval from the scheduled
     * start time. Mutually exclusive with {@link #fixedDelayMillis()}; must be greater than zero
     * to select fixed-rate scheduling.
     */
    long fixedRateMillis() default -1;

    /**
     * Fixed-delay interval in milliseconds: the next run starts the given delay after the
     * previous run finishes. Mutually exclusive with {@link #fixedRateMillis()}; must be greater
     * than zero to select fixed-delay scheduling.
     */
    long fixedDelayMillis() default -1;

    /**
     * Delay in milliseconds before the first run. Must not be negative.
     */
    long initialDelayMillis() default 0;
}
