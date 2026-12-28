package dev.realmframework.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.realmframework.core.banner.BannerPrinter;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.calamity.DragonAttackInterceptor;
import dev.realmframework.core.calamity.TerminalInterception;
import dev.realmframework.core.calamity.UnderSiegeInspector;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.di.InterceptionFactory;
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

    private Realm() {
    }

    /** Starts a kingdom with default settings: seed 42, ephemeral port, banner from system property. */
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
        double dragonProbability = DragonAttack.probabilityFromSystem();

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

        InterceptionFactory interceptionFactory = (beanClass, displayName) ->
                new DragonAttackInterceptor(config.seed, dragonProbability, beanClass, displayName,
                        TerminalInterception.INSTANCE);
        Container container = new Container(guildTypes, diagnostics, interceptionFactory);
        container.initialize();

        HttpTransport transport = null;
        try {
            Router router = RouteRegistrar.buildRouter(container);
            HttpDispatcher dispatcher = new HttpDispatcher(router, new ObjectMapper(), config.seed, diagnostics);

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
                    container.definitions().size(), port, config.seed, dragonProbability, dragonTargets);
            BannerPrinter.print(state, bannerMode, System.out);
            return new RealmRuntime(port, config.seed, transport, container, diagnostics);
        } catch (RuntimeException | Error e) {
            try {
                if (transport != null) {
                    transport.close();
                }
            } catch (RuntimeException | Error closeFailure) {
                e.addSuppressed(closeFailure);
            } finally {
                container.close();
            }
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
