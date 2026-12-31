package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.calamity.UnderSiegeInspector;
import dev.realmframework.core.config.Edicts;
import dev.realmframework.core.di.InterceptionFactory;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.Interception;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The calamity engine: captures the realm's calamity settings and boot instant once at boot,
 * owns the bounded calamity ledger, and builds the per-bean interception chain.
 *
 * <p>The chain is composed in a fixed deterministic order: Bandit incoming edge guard (only for
 * dependency Guilds targeted by a bandit edge) &rarr; King's Madness (only for Guilds declaring
 * {@code KINGS_MADNESS}) &rarr; Winter Is Coming &rarr; Famine &rarr;
 * Plague &rarr; Dragon Attack &rarr; Peasant Rebellion &rarr; Bandit outgoing (only for Guilds
 * declaring {@code BANDIT_RAID}) &rarr; terminal invocation.
 * Each rolling link checks the resolved {@code @UnderSiege} declaration for the called method,
 * keeps independent per-calamity call counters and records every covered decision in the ledger.
 * When {@code realm.calamities.enabled} is {@code false} the engine builds a terminal-only chain:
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
    private volatile Map<Class<?>, Set<Class<?>>> dependencyGraph = Map.of();
    private volatile Set<Class<?>> banditEdgeDependencyTargets = Set.of();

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

    /**
     * Supplies the container's direct constructor-injection dependency graph before
     * {@code Container.initialize()} creates or proxies beans. The engine derives which dependency
     * Guild types are targets of a Bandit Raid edge from this graph and from the Guilds that
     * declare {@link Calamity#BANDIT_RAID}.
     */
    public void setDependencyGraph(Map<Class<?>, Set<Class<?>>> graph) {
        Map<Class<?>, Set<Class<?>>> copy = new LinkedHashMap<>();
        Set<Class<?>> targets = new TreeSet<>(Comparator.comparing(Class::getName));
        if (graph != null) {
            for (Map.Entry<Class<?>, Set<Class<?>>> entry : graph.entrySet()) {
                Class<?> consumer = Objects.requireNonNull(entry.getKey(), "dependency graph consumer");
                Set<Class<?>> dependencies = new TreeSet<>(Comparator.comparing(Class::getName));
                if (entry.getValue() != null) {
                    for (Class<?> dependency : entry.getValue()) {
                        if (dependency != null) {
                            dependencies.add(dependency);
                        }
                    }
                }
                Set<Class<?>> immutableDependencies = Collections.unmodifiableSet(dependencies);
                copy.put(consumer, immutableDependencies);
                if (UnderSiegeInspector.declares(consumer, Calamity.BANDIT_RAID)) {
                    targets.addAll(immutableDependencies);
                }
            }
        }
        this.dependencyGraph = Collections.unmodifiableMap(copy);
        this.banditEdgeDependencyTargets = Collections.unmodifiableSet(targets);
    }

    /** Whether a bean type must be proxied: a declared calamity or a bandit-edge dependency target. */
    @Override
    public boolean requiresInterception(Class<?> beanClass) {
        return UnderSiegeInspector.applies(beanClass) || banditEdgeDependencyTargets.contains(beanClass);
    }

    @Override
    public Interception createChain(Class<?> beanClass, String guildDisplayName) {
        if (!settings.enabled()) {
            return TerminalInterception.INSTANCE;
        }
        CalamityCallCounters counters = new CalamityCallCounters();
        Interception chain = TerminalInterception.INSTANCE;

        // Fixed chain order: [Bandit incoming guard] -> King's Madness -> Winter -> Famine ->
        // Plague -> Dragon Attack -> Peasant Rebellion -> [Bandit outgoing] -> Terminal.
        // Build from the end so each link's `next` is the following link, and per-instance state
        // (the Famine gate and shared call counters) belongs to this chain.
        double banditBase = settings.banditRaidProbability();
        double banditSeverity = settings.severity(Calamity.BANDIT_RAID);
        double banditEffective = BanditRaid.effectiveProbability(banditBase, banditSeverity);
        if (UnderSiegeInspector.declares(beanClass, Calamity.BANDIT_RAID)) {
            Set<Class<?>> dependencies = dependencyGraph.getOrDefault(beanClass, Set.of());
            chain = new BanditOutgoingInterceptor(
                    seed,
                    banditBase,
                    banditSeverity,
                    banditEffective,
                    beanClass,
                    guildDisplayName,
                    dependencies,
                    counters,
                    chain,
                    ledger,
                    clock);
        }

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

        double famineSeverity = settings.severity(Calamity.FAMINE);
        FamineInterceptor famineInterceptor = new FamineInterceptor(
                seed,
                settings.famineCapacity(),
                famineSeverity,
                settings.famineQueue(),
                settings.famineWaitMillis(),
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);
        chain = famineInterceptor;

        double winterSeverity = settings.severity(Calamity.WINTER_IS_COMING);
        chain = new WinterInterceptor(
                seed,
                winterSeverity,
                settings.winterRampMillis(),
                settings.winterDelayMillis(),
                settings.maxDelayMillis(),
                bootInstant,
                beanClass,
                guildDisplayName,
                counters,
                chain,
                ledger,
                clock);

        // Build King's Madness delegate map: one terminal-linked interceptor per selectable calamity.
        double madnessBase = settings.kingsMadnessProbability();
        double madnessSeverity = settings.severity(Calamity.KINGS_MADNESS);
        double madnessEffective = clampProbability(madnessBase * madnessSeverity);
        if (UnderSiegeInspector.declares(beanClass, Calamity.KINGS_MADNESS)) {
            java.util.EnumMap<Calamity, Interception> delegates =
                    new java.util.EnumMap<>(Calamity.class);

            // BANDIT_RAID delegate: same as normal BanditOutgoing → Terminal
            Set<Class<?>> banditDeps = dependencyGraph.getOrDefault(beanClass, Set.of());
            delegates.put(Calamity.BANDIT_RAID, new BanditOutgoingInterceptor(
                    seed, banditBase, banditSeverity, banditEffective,
                    beanClass, guildDisplayName, banditDeps, counters,
                    TerminalInterception.INSTANCE, ledger, clock));

            // PEASANT_REBELLION delegate → Terminal
            delegates.put(Calamity.PEASANT_REBELLION, new PeasantRebellionInterceptor(
                    seed, peasantBase, peasantSeverity, clampProbability(peasantBase * peasantSeverity),
                    beanClass, guildDisplayName, counters,
                    TerminalInterception.INSTANCE, ledger, clock));

            // DRAGON_ATTACK delegate → Terminal
            delegates.put(Calamity.DRAGON_ATTACK, new DragonAttackInterceptor(
                    seed, dragonBase, dragonSeverity, clampProbability(dragonBase * dragonSeverity),
                    beanClass, guildDisplayName, counters,
                    TerminalInterception.INSTANCE, ledger, clock));

            // PLAGUE delegate → Terminal
            delegates.put(Calamity.PLAGUE, new PlagueInterceptor(
                    seed, plagueBase, plagueSeverity, clampProbability(plagueBase * plagueSeverity),
                    settings.plagueDelayMillis(), settings.maxDelayMillis(),
                    beanClass, guildDisplayName, counters,
                    TerminalInterception.INSTANCE, ledger, clock));

            // FAMINE delegate: reuse the same FamineGate so per-bean slot counting is shared
            delegates.put(Calamity.FAMINE, new FamineInterceptor(
                    seed, settings.famineCapacity(), famineSeverity, settings.famineWaitMillis(),
                    beanClass, guildDisplayName, counters,
                    TerminalInterception.INSTANCE, ledger, clock, famineInterceptor.gate()));

            // WINTER_IS_COMING delegate → Terminal
            delegates.put(Calamity.WINTER_IS_COMING, new WinterInterceptor(
                    seed, winterSeverity, settings.winterRampMillis(), settings.winterDelayMillis(),
                    settings.maxDelayMillis(), bootInstant, beanClass, guildDisplayName, counters,
                    TerminalInterception.INSTANCE, ledger, clock));

            chain = new KingsMadnessInterceptor(
                    seed, madnessBase, madnessSeverity, madnessEffective,
                    beanClass, guildDisplayName, counters, chain, ledger, clock, delegates);
        }

        if (banditEdgeDependencyTargets.contains(beanClass)) {
            chain = new BanditIncomingEdgeGuard(
                    seed,
                    banditBase,
                    banditSeverity,
                    beanClass,
                    guildDisplayName,
                    counters,
                    chain,
                    ledger,
                    clock);
        }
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
