package dev.realmframework.test;

import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.guilds.RoyalCalendar;
import dev.realmframework.guilds.TownCrier;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionConfigurationException;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;
import org.junit.jupiter.api.extension.ParameterResolver;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/**
 * JUnit 5 extension backing {@link RealmTest}. Boots a fresh realm before each test
 * method and closes it after. Resolves {@link RealmHandle}, {@link MutableClock},
 * {@link Clock}, {@link Edicts}, {@link CalamityLedger},
 * {@link dev.realmframework.guilds.TownCrier} and
 * {@link dev.realmframework.guilds.RoyalCalendar} as test method parameters.
 *
 * <p>Use via {@link RealmTest} — do not register this extension directly.
 */
public final class RealmTestExtension
        implements BeforeEachCallback, AfterEachCallback, ParameterResolver {

    private static final Namespace NS = Namespace.create(RealmTestExtension.class);
    // Using State.class as the key avoids magic strings and is idiomatic for JUnit stores.
    private static final Object KEY = State.class;

    /** Required public no-arg constructor for JUnit 5 extension registration. */
    public RealmTestExtension() {
    }

    // -------------------------------------------------------------------------
    // BeforeEachCallback
    // -------------------------------------------------------------------------

    @Override
    public void beforeEach(ExtensionContext context) {
        RealmTest annotation = resolveAnnotation(context);

        // Parse the start instant — fail fast with a clear message.
        Instant startInstant;
        try {
            startInstant = Instant.parse(annotation.startInstant());
        } catch (DateTimeParseException e) {
            throw new ExtensionConfigurationException(
                    "@RealmTest startInstant \"" + annotation.startInstant()
                            + "\" is not a valid ISO-8601 instant (e.g. \"2026-01-01T00:00:00Z\").", e);
        }

        MutableClock clock = MutableClock.at(startInstant, ZoneOffset.UTC);

        RealmHandle handle = Realm.builder()
                .seed(annotation.seed())
                .port(annotation.port())
                .banner(annotation.banner())
                .profiles(annotation.profiles())
                .clock(clock)
                .establish(annotation.kingdom());

        // Guard against accidental double-registration (e.g. @ExtendWith on top of @RealmTest).
        if (context.getStore(NS).get(KEY, State.class) != null) {
            handle.close();
            throw new ExtensionConfigurationException(
                    "RealmTestExtension is already active for this test context. "
                            + "Do not register it via @ExtendWith in addition to using @RealmTest.");
        }
        context.getStore(NS).put(KEY, new State(handle, clock));
    }

    // -------------------------------------------------------------------------
    // AfterEachCallback
    // -------------------------------------------------------------------------

    @Override
    public void afterEach(ExtensionContext context) {
        State state = context.getStore(NS).remove(KEY, State.class);
        if (state != null) {
            state.handle().close();
        }
    }

    // -------------------------------------------------------------------------
    // ParameterResolver
    // -------------------------------------------------------------------------

    @Override
    public boolean supportsParameter(ParameterContext paramCtx, ExtensionContext extCtx) {
        Class<?> type = paramCtx.getParameter().getType();
        return type == RealmHandle.class
                || type == Clock.class
                || type == MutableClock.class
                || type == Edicts.class
                || type == CalamityLedger.class
                || type == TownCrier.class
                || type == RoyalCalendar.class;
    }

    @Override
    public Object resolveParameter(ParameterContext paramCtx, ExtensionContext extCtx) {
        State state = extCtx.getStore(NS).get(KEY, State.class);
        if (state == null) {
            throw new ParameterResolutionException(
                    "No active Realm found for parameter '"
                            + paramCtx.getParameter().getName()
                            + "'. Ensure the test class or method is annotated with @RealmTest.");
        }
        Class<?> type = paramCtx.getParameter().getType();
        if (type == RealmHandle.class) {
            return state.handle();
        }
        if (type == MutableClock.class || type == Clock.class) {
            return state.clock();
        }
        if (type == Edicts.class) {
            return state.handle().bean(Edicts.class);
        }
        if (type == CalamityLedger.class) {
            return state.handle().ledger();
        }
        if (type == TownCrier.class) {
            return state.handle().bean(TownCrier.class);
        }
        if (type == RoyalCalendar.class) {
            return state.handle().bean(RoyalCalendar.class);
        }
        throw new ParameterResolutionException(
                "Unsupported parameter type: " + type.getName());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static RealmTest resolveAnnotation(ExtensionContext context) {
        // Method-level annotation takes precedence over class-level.
        Method testMethod = context.getRequiredTestMethod();
        RealmTest annotation = testMethod.getAnnotation(RealmTest.class);
        if (annotation != null) {
            return annotation;
        }
        Class<?> testClass = context.getRequiredTestClass();
        annotation = testClass.getAnnotation(RealmTest.class);
        if (annotation != null) {
            return annotation;
        }
        throw new ExtensionConfigurationException(
                "No @RealmTest annotation found on test method '"
                        + testMethod.getName() + "' or its class '"
                        + testClass.getSimpleName()
                        + "'. Annotate the test class or method with @RealmTest(kingdom = MyKingdom.class).");
    }

    // -------------------------------------------------------------------------
    // Internal state record
    // -------------------------------------------------------------------------

    private record State(RealmHandle handle, MutableClock clock) {
    }
}
