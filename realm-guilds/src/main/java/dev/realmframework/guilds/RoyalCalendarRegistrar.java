package dev.realmframework.guilds;

import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.Scope;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Finds {@code @CalendarJob} methods on the container's singleton Guilds and registers them with
 * the {@link RoyalCalendar}.
 */
public final class RoyalCalendarRegistrar {

    private RoyalCalendarRegistrar() {
    }

    /**
     * Registers every {@code @CalendarJob} method declared by the container's singleton beans with
     * {@code calendar} as pending jobs. Scheduling begins later, when the realm calls
     * {@link RoyalCalendar#start()}.
     *
     * @throws RealmDispute with {@code REALM-JOB-001} if a prototype Guild declares a
     *                      {@code @CalendarJob} method or a job annotation is invalid
     */
    public static void register(Container container, RoyalCalendar calendar) {
        Objects.requireNonNull(container, "container");
        Objects.requireNonNull(calendar, "calendar");
        rejectPrototypeJobs(container);
        for (Container.Bean bean : container.beans()) {
            Class<?> beanType = bean.type();
            Object instance = bean.instance();
            for (Method method : GuildMethodScan.annotatedMethods(beanType, CalendarJob.class)) {
                CalendarJob job = method.getAnnotation(CalendarJob.class);
                validate(beanType, method, job);
                method.setAccessible(true);
                calendar.addJob(beanType, instance, method, job.fixedRateMillis(),
                        job.fixedDelayMillis(), job.initialDelayMillis());
            }
        }
    }

    private static void rejectPrototypeJobs(Container container) {
        for (Container.Definition definition : container.definitions()) {
            if (definition.scope() != Scope.PROTOTYPE) {
                continue;
            }
            List<Method> jobs = GuildMethodScan.annotatedMethods(definition.type(), CalendarJob.class);
            if (jobs.isEmpty()) {
                continue;
            }
            String methods = jobs.stream()
                    .map(GuildMethodScan::describe)
                    .collect(Collectors.joining(", "));
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.JOB_INVALID,
                    Severity.ERROR,
                    "Prototype Guild " + definition.type().getName()
                            + " declares @CalendarJob method(s) [" + methods
                            + "]; @CalendarJob jobs require singleton Guilds.",
                    "The Guild of " + DisplayNames.of(definition.type())
                            + " is summoned anew on every occasion and cannot hold a seat in the Royal Calendar.",
                    "Move the @CalendarJob method(s) onto a singleton Guild, or change "
                            + definition.type().getSimpleName()
                            + " to @Guild(scope = Scope.SINGLETON)."));
        }
    }

    private static void validate(Class<?> beanType, Method method, CalendarJob job) {
        if (Modifier.isStatic(method.getModifiers())) {
            throw invalidJob(beanType, method,
                    "it is static; @CalendarJob methods must be instance methods.");
        }
        if (method.getParameterCount() != 0) {
            throw invalidJob(beanType, method,
                    "it declares " + method.getParameterCount()
                            + " parameter(s); @CalendarJob methods must declare zero parameters.");
        }
        if (method.getReturnType() != void.class) {
            throw invalidJob(beanType, method,
                    "it returns " + method.getReturnType().getTypeName()
                            + "; @CalendarJob methods must return void.");
        }
        boolean fixedRate = job.fixedRateMillis() > 0;
        boolean fixedDelay = job.fixedDelayMillis() > 0;
        if (fixedRate == fixedDelay) {
            throw invalidJob(beanType, method,
                    "exactly one of fixedRateMillis or fixedDelayMillis must be > 0 "
                            + "(fixedRateMillis=" + job.fixedRateMillis()
                            + ", fixedDelayMillis=" + job.fixedDelayMillis() + ").");
        }
        if (job.initialDelayMillis() < 0) {
            throw invalidJob(beanType, method,
                    "initialDelayMillis must be >= 0 (was " + job.initialDelayMillis() + ").");
        }
    }

    private static RealmDispute invalidJob(Class<?> beanType, Method method, String reason) {
        String target = GuildMethodScan.describe(method);
        return new RealmDispute(new RealmDiagnostic(
                DiagnosticCodes.JOB_INVALID,
                Severity.ERROR,
                "Invalid @CalendarJob method " + target + " on Guild " + beanType.getName()
                        + ": " + reason,
                "The Royal Calendar cannot ring the bell for the Guild of "
                        + DisplayNames.of(beanType) + ": " + target + " is not a proper calendar job.",
                "Declare @CalendarJob methods as non-static void methods with no parameters, "
                        + "exactly one positive fixedRateMillis or fixedDelayMillis, and a "
                        + "non-negative initialDelayMillis."));
    }
}
