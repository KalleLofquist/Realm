package dev.realmframework.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.calamities.CalamityEngine;
import dev.realmframework.core.banner.BannerPrinter;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.calamity.UnderSiegeInspector;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.config.EdictsLoader;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.http.HttpDispatcher;
import dev.realmframework.core.http.JdkHttpTransport;
import dev.realmframework.core.http.RouteRegistrar;
import dev.realmframework.core.http.Router;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.core.scan.ClassGraphScanner;
import dev.realmframework.core.spi.ClassScanner;
import dev.realmframework.core.spi.HttpTransport;
import dev.realmframework.guard.GuardRegistry;
import dev.realmframework.guard.GuardSettings;
import dev.realmframework.guard.RealmMetrics;
import dev.realmframework.guard.RoyalGuardRegistrar;
import dev.realmframework.guilds.RoyalCalendar;
import dev.realmframework.guilds.RoyalCalendarRegistrar;
import dev.realmframework.guilds.TownCrier;
import dev.realmframework.guilds.TownCrierRegistrar;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The entry point of the Realm: {@code Realm.establish(MyKingdom.class)}.
 */
public final class Realm {

    public static final long DEFAULT_SEED = 42L;
    public static final int DEFAULT_PORT = 0;
    public static final String BANNER_PROPERTY = "realm.banner";
    public static final String PROFILES_PROPERTY = Edicts.PROFILES_PROPERTY;
    public static final String PROFILES_ENV = Edicts.PROFILES_ENV;

    private Realm() {
    }

    /** Starts a kingdom with default settings: seed 42, ephemeral port, banner from system property, default SystemUTC clock. */
    public static RealmHandle establish(Class<?> kingdomClass) {
        return builder().establish(kingdomClass);
    }

    /** Starts configuring a realm. */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private long seed = DEFAULT_SEED;
        private int port = DEFAULT_PORT;
        private Banner banner;
        private List<String> profiles;
        private Clock clock = Clock.systemUTC();

        private Builder() {
        }

        public Builder seed(long seed) {
            this.seed = seed;
            return this;
        }

        public Builder port(int port) {
            if (port < 0 || port > 65535) {
                throw new IllegalArgumentException("Port out of range: " + port);
            }
            this.port = port;
            return this;
        }

        public Builder banner(Banner banner) {
            this.banner = Objects.requireNonNull(banner, "banner");
            return this;
        }

        /**
         * Sets the clock available to Guilds as an injectable framework bean.
         * Defaults to {@link Clock#systemUTC()}.
         */
        public Builder clock(Clock clock) {
            this.clock = Objects.requireNonNull(clock, "clock");
            return this;
        }

        /**
         * Sets the active profiles explicitly, overriding the {@code realm.profiles.active} system
         * property and the {@code REALM_PROFILES_ACTIVE} environment variable. Calling with no
         * arguments explicitly selects no profiles.
         */
        public Builder profiles(String... profiles) {
            Objects.requireNonNull(profiles, "profiles");
            List<String> normalized = new ArrayList<>(profiles.length);
            for (String profile : profiles) {
                normalized.add(Objects.requireNonNull(profile, "profile").trim());
            }
            this.profiles = List.copyOf(normalized);
            return this;
        }

        public RealmHandle establish(Class<?> kingdomClass) {
            Objects.requireNonNull(kingdomClass, "kingdomClass");
            Diagnostics diagnostics = new Diagnostics();
            try {
                return boot(this, kingdomClass, diagnostics);
            } catch (RealmDispute dispute) {
                diagnostics.emit(dispute.diagnostic());
                throw dispute;
            }
        }
    }

    private static RealmHandle boot(Builder config, Class<?> kingdomClass, Diagnostics diagnostics) {
        Banner bannerMode = resolveBanner(config.banner);

        Kingdom kingdom = kingdomClass.getAnnotation(Kingdom.class);
        if (kingdom == null) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.CFG_INVALID_KINGDOM,
                    Severity.ERROR,
                    "Class " + kingdomClass.getName() + " is not annotated with @Kingdom.",
                    "The King looked for a crown and found none on " + kingdomClass.getSimpleName() + ".",
                    "Annotate " + kingdomClass.getSimpleName() + " with @Kingdom and pass it to Realm.establish(...)."));
        }

        List<String> packages = resolvePackages(kingdom, kingdomClass);

        Map<String, String> environment = System.getenv();
        Edicts edicts = EdictsLoader.load(config.profiles,
                System.getProperty(PROFILES_PROPERTY),
                environment.get(PROFILES_ENV),
                kingdomClass.getClassLoader(),
                environment);

        GuardSettings guardSettings = GuardSettings.resolve(edicts);

        CalamityEngine calamityEngine = new CalamityEngine(config.seed, config.clock, edicts, diagnostics);
        CalamityLedger ledger = calamityEngine.ledger();
        RealmMetrics realmMetrics = new RealmMetrics(ledger);

        ClassScanner scanner = new ClassGraphScanner(kingdomClass.getClassLoader());
        Map<String, Class<?>> classesByName = new LinkedHashMap<>();
        for (String basePackage : packages) {
            for (Class<?> candidate : scanner.scan(basePackage)) {
                classesByName.putIfAbsent(candidate.getName(), candidate);
            }
        }
        List<Class<?>> guildTypes = new ArrayList<>();
        for (Class<?> candidate : classesByName.values()) {
            if (candidate.isAnnotationPresent(Guild.class)) {
                guildTypes.add(candidate);
            }
        }

        TownCrier townCrier = new TownCrier(diagnostics);
        RoyalCalendar calendar = new RoyalCalendar(diagnostics);

        Container container = new Container(guildTypes, diagnostics, calamityEngine,
                Map.of(Edicts.class, edicts, Clock.class, config.clock,
                        TownCrier.class, townCrier, RoyalCalendar.class, calendar,
                        CalamityLedger.class, ledger));
        calamityEngine.setDependencyGraph(container.dependencyGraph());
        container.initialize();

        TownCrierRegistrar.register(container, townCrier);
        RoyalCalendarRegistrar.register(container, calendar);

        HttpTransport transport = null;
        try {
            GuardRegistry guards = RoyalGuardRegistrar.register(container);
            Router router = RouteRegistrar.buildRouter(container);
            HttpDispatcher dispatcher = new HttpDispatcher(router, new ObjectMapper(), config.seed,
                    diagnostics, guards, guardSettings, realmMetrics, kingdomClass.getSimpleName());

            // Only report dragon targets for beans that were actually wrapped by the proxy.
            List<String> dragonTargets = new ArrayList<>();
            for (Container.Bean bean : container.beans()) {
                if (bean.intercepted() && UnderSiegeInspector.hasActiveCalamity(bean.type())) {
                    dragonTargets.add(DisplayNames.of(bean.type()));
                }
            }

            transport = new JdkHttpTransport(config.port, config.seed);
            transport.handler(dispatcher);
            transport.start();
            int port = transport.port();
            BannerPrinter.State state = new BannerPrinter.State(
                    container.definitions().size(), port, config.seed,
                    calamityEngine.settings().dragonProbability(), dragonTargets);
            BannerPrinter.print(state, bannerMode, System.out);
            calendar.start();
            return new RealmRuntime(port, config.seed, transport, calendar, townCrier, container, diagnostics,
                    ledger);
        } catch (RuntimeException | Error e) {
            try {
                if (transport != null) {
                    transport.close();
                }
            } catch (RuntimeException | Error closeFailure) {
                e.addSuppressed(closeFailure);
            }
            try {
                calendar.close();
            } catch (RuntimeException | Error closeFailure) {
                e.addSuppressed(closeFailure);
            }
            try {
                townCrier.close();
            } catch (RuntimeException | Error closeFailure) {
                e.addSuppressed(closeFailure);
            }
            container.close();
            throw e;
        }
    }

    private static List<String> resolvePackages(Kingdom kingdom, Class<?> kingdomClass) {
        List<String> packages = new ArrayList<>();
        for (String candidate : kingdom.scan()) {
            if (candidate != null && !candidate.isBlank()) {
                packages.add(candidate.trim());
            }
        }
        if (!packages.isEmpty()) {
            return packages;
        }
        String packageName = kingdomClass.getPackageName();
        if (packageName == null || packageName.isBlank()) {
            throw new RealmDispute(new RealmDiagnostic(
                    DiagnosticCodes.CFG_INVALID_KINGDOM,
                    Severity.ERROR,
                    "Kingdom " + kingdomClass.getName() + " lies in the default package and has no @Kingdom(scan=...).",
                    "The King's scribes cannot survey the whole realm without knowing which lands to read.",
                    "Move the Kingdom into a named package or declare @Kingdom(scan = \"your.package\")."));
        }
        packages.add(packageName);
        return packages;
    }

    private static Banner resolveBanner(Banner explicit) {
        if (explicit != null) {
            return explicit;
        }
        String raw = System.getProperty(BANNER_PROPERTY);
        if (raw == null || raw.isBlank()) {
            return System.console() == null ? Banner.QUIET : Banner.VERBOSE;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "VERBOSE" -> Banner.VERBOSE;
            case "QUIET" -> Banner.QUIET;
            case "OFF" -> Banner.OFF;
            default -> Banner.VERBOSE;
        };
    }
}
