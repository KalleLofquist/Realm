package dev.realmframework.test;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import org.junit.jupiter.api.extension.ExtendWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Boots a fresh {@link dev.realmframework.core.RealmHandle} before each test method and
 * closes it afterwards. Annotate the test class (applies to all methods) and optionally
 * override with a method-level annotation. Method-level annotations take priority.
 *
 * <p>Test method parameters of the following types are resolved by the harness:
 * <ul>
 *   <li>{@link dev.realmframework.core.RealmHandle} — the running realm</li>
 *   <li>{@link MutableClock} or {@link java.time.Clock} — the shared controllable clock</li>
 *   <li>{@link dev.realmframework.core.config.Edicts} — the loaded configuration</li>
 *   <li>{@link dev.realmframework.core.CalamityLedger} — the calamity ledger</li>
 *   <li>{@link dev.realmframework.guilds.TownCrier} — the realm's event bus</li>
 *   <li>{@link dev.realmframework.guilds.RoyalCalendar} — the realm's job scheduler</li>
 * </ul>
 *
 * <p>The clock starts at {@link #startInstant()} (default: epoch UTC). Active profiles are
 * always taken from the annotation — ambient system-property/environment profile settings
 * are ignored, so tests are hermetic. Use {@link #profiles()} to select profiles.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@ExtendWith(RealmTestExtension.class)
public @interface RealmTest {

    /** The {@code @Kingdom} class to boot. Required. */
    Class<?> kingdom();

    /** Seed of fate passed to {@link Realm.Builder#seed(long)}. Defaults to {@link Realm#DEFAULT_SEED}. */
    long seed() default Realm.DEFAULT_SEED;

    /** Listen port passed to {@link Realm.Builder#port(int)}. Defaults to {@link Realm#DEFAULT_PORT} (ephemeral). */
    int port() default Realm.DEFAULT_PORT;

    /** Banner mode. Defaults to {@link Banner#OFF} to suppress output in tests. */
    Banner banner() default Banner.OFF;

    /**
     * Active profiles, passed explicitly to {@link Realm.Builder#profiles(String...)}. An empty
     * array selects no profiles and overrides any ambient {@code realm.profiles.active} property.
     */
    String[] profiles() default {};

    /**
     * ISO-8601 string parsed as the starting instant for the {@link MutableClock}. Defaults to the
     * Unix epoch ({@code "1970-01-01T00:00:00Z"}). An invalid value causes an
     * {@link org.junit.jupiter.api.extension.ExtensionConfigurationException} at test start.
     */
    String startInstant() default "1970-01-01T00:00:00Z";
}
