package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.di.InterceptionFactory;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.Interception;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * The calamity engine: captures the realm's calamity settings and boot instant once at boot,
 * owns the bounded calamity ledger, and builds the per-bean interception chain.
 *
 * <p>In this slice only the dragon attack is active. When {@code realm.calamities.enabled} is
 * {@code false} the engine builds a terminal-only chain: besieged Guilds are still proxied, but
 * no calamity decision is made and no ledger entry is recorded.
 */
public final class CalamityEngine implements InterceptionFactory {

    private final long seed;
    private final Clock clock;
    private final Diagnostics diagnostics;
    private final CalamitySettings settings;
    private final BoundedCalamityLedger ledger;
    private final Instant bootInstant;

    /**
     * Resolves calamity settings and creates the engine. The clock instant is captured as the
     * realm boot instant and used to timestamp ledger entries.
     */
    public CalamityEngine(long seed, Clock clock, Edicts edicts, Diagnostics diagnostics) {
        this.seed = seed;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.diagnostics = Objects.requireNonNull(diagnostics, "diagnostics");
        this.settings = CalamitySettings.resolve(Objects.requireNonNull(edicts, "edicts"));
        this.ledger = new BoundedCalamityLedger(settings.ledgerCapacity());
        this.bootInstant = clock.instant();
    }

    /** The resolved boot-time calamity settings. */
    public CalamitySettings settings() {
        return settings;
    }

    /** The bounded ledger owned by this engine. */
    public BoundedCalamityLedger ledger() {
        return ledger;
    }

    /** The instant captured from the realm clock at boot (for later Winter ramp use). */
    public Instant bootInstant() {
        return bootInstant;
    }

    /** Diagnostics facility for later calamity slices. */
    public Diagnostics diagnostics() {
        return diagnostics;
    }

    @Override
    public Interception createChain(Class<?> beanClass, String guildDisplayName) {
        if (!settings.enabled()) {
            return TerminalInterception.INSTANCE;
        }
        double baseProbability = settings.dragonProbability();
        double severity = settings.severity(Calamity.DRAGON_ATTACK);
        double effectiveProbability = clampProbability(baseProbability * severity);
        return new DragonAttackInterceptor(
                seed,
                baseProbability,
                severity,
                effectiveProbability,
                beanClass,
                guildDisplayName,
                new CalamityCallCounters(),
                TerminalInterception.INSTANCE,
                ledger,
                clock);
    }

    private static double clampProbability(double probability) {
        if (probability <= 0.0) {
            return 0.0;
        }
        if (probability >= 1.0) {
            return 1.0;
        }
        return probability;
    }
}
