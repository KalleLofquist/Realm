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
 * <p>The chain is composed in a fixed deterministic order:
 * Famine &rarr; Plague &rarr; Dragon Attack &rarr; Peasant Rebellion &rarr; terminal invocation.
 * Each link checks the resolved {@code @UnderSiege} declaration for the called method, keeps
 * independent per-calamity call counters and records every covered decision in the ledger. When
 * {@code realm.calamities.enabled} is {@code false} the engine builds a terminal-only chain:
 * besieged Guilds are still proxied, but no calamity decision is made and no ledger entry is
 * recorded.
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
        CalamityCallCounters counters = new CalamityCallCounters();
        Interception chain = TerminalInterception.INSTANCE;

        // Fixed chain order: Famine -> Plague -> Dragon Attack -> Peasant Rebellion -> Terminal.
        // Build from the end so each link's `next` is the following link, and per-instance state
        // (the Famine gate and shared call counters) belongs to this chain.
        double peasantBase = settings.peasantRebellionProbability();
        double peasantSeverity = settings.severity(Calamity.PEASANT_REBELLION);
        chain = new PeasantRebellionInterceptor(
                seed,
                peasantBase,
                peasantSeverity,
                clampProbability(peasantBase * peasantSeverity),
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);

        double dragonBase = settings.dragonProbability();
        double dragonSeverity = settings.severity(Calamity.DRAGON_ATTACK);
        chain = new DragonAttackInterceptor(
                seed,
                dragonBase,
                dragonSeverity,
                clampProbability(dragonBase * dragonSeverity),
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);

        double plagueBase = settings.plagueProbability();
        double plagueSeverity = settings.severity(Calamity.PLAGUE);
        chain = new PlagueInterceptor(
                seed,
                plagueBase,
                plagueSeverity,
                clampProbability(plagueBase * plagueSeverity),
                settings.plagueDelayMillis(),
                settings.maxDelayMillis(),
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);

        chain = new FamineInterceptor(
                seed,
                settings.famineCapacity(),
                settings.severity(Calamity.FAMINE),
                settings.famineQueue(),
                settings.famineWaitMillis(),
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);
        return chain;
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
