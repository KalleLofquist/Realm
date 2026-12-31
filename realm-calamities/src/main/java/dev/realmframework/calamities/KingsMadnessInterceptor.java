package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Interception link implementing the King's Madness: a seeded meta-calamity that deterministically
 * selects one of the other six calamities per covered call and delegates to that calamity's own
 * interceptor (pointing to {@link TerminalInterception#INSTANCE} as its continuation).
 *
 * <p>Chain position: immediately after {@link BanditIncomingEdgeGuard}, before all other calamity
 * links. When madness does not trigger (probability miss or global kill switch), the full normal
 * chain runs via {@code next.invoke(invocation)}.
 *
 * <p>When madness triggers it records a {@link CalamityLedger.Outcome#SELECTED} entry and then
 * invokes the selected calamity's terminal-linked interceptor, which records its own entry as
 * normal. If {@link Calamity#BANDIT_RAID} is selected but the bean has no dependency edges, the
 * BanditOutgoingInterceptor records a {@code NOT_TRIGGERED} entry (no edges to cut) and the call
 * proceeds normally.
 */
final class KingsMadnessInterceptor implements Interception {

    private final long seed;
    private final double baseProbability;
    private final double severity;
    private final double effectiveProbability;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final CalamityCallCounters counters;
    private final Interception next;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;
    /** Per-calamity terminal-linked interceptors for delegation. */
    private final Map<Calamity, Interception> delegates;

    /**
     * @param delegates map of calamity → interceptor-pointing-to-terminal, one entry per
     *                  selectable calamity (all six non-King's-Madness calamities).
     */
    KingsMadnessInterceptor(long seed, double baseProbability, double severity,
                            double effectiveProbability, Class<?> beanClass, String guildDisplayName,
                            CalamityCallCounters counters, Interception next,
                            BoundedCalamityLedger ledger, Clock clock,
                            Map<Calamity, Interception> delegates) {
        this.seed = seed;
        this.baseProbability = baseProbability;
        this.severity = severity;
        this.effectiveProbability = effectiveProbability;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.delegates = new EnumMap<>(Objects.requireNonNull(delegates, "delegates"));
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (!UnderSiegeInspector.covers(beanClass, method, Calamity.KINGS_MADNESS)) {
            return next.invoke(invocation);
        }
        String signature = DragonAttack.signatureOf(method);
        long callIndex = counters.next(Calamity.KINGS_MADNESS, signature);

        // Apply winter scaling to madness probability.
        double winterFactor = WinterContext.findFor(beanClass);
        double activeProbability = (winterFactor >= 0.0)
                ? Math.min(1.0, Math.max(0.0, effectiveProbability * winterFactor))
                : effectiveProbability;

        CalamityRoll.Decision decision = CalamityRoll.decide(
                seed, Calamity.KINGS_MADNESS, signature, callIndex, activeProbability);

        if (!decision.fires()) {
            String winterNote = winterFactor >= 0.0
                    ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
            ledger.record(new CalamityLedger.Entry(
                    clock.instant(), seed, Calamity.KINGS_MADNESS, guildDisplayName, signature,
                    callIndex, baseProbability, severity, decision.roll(),
                    CalamityLedger.Outcome.NOT_TRIGGERED,
                    "King's Madness did not strike for " + signature + " at call #" + callIndex
                            + " (roll " + decision.roll() + ", probability " + activeProbability
                            + winterNote + ")."));
            return next.invoke(invocation);
        }

        // Select one of the six calamities deterministically.
        Calamity selected = KingsMadness.select(seed, signature, callIndex);
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        String selectionDetail = "King's Madness selected " + selected.name() + " for " + signature
                + " at call #" + callIndex + " (probability " + activeProbability + winterNote + ").";
        ledger.record(new CalamityLedger.Entry(
                clock.instant(), seed, Calamity.KINGS_MADNESS, guildDisplayName, signature,
                callIndex, baseProbability, severity, decision.roll(),
                CalamityLedger.Outcome.SELECTED,
                selectionDetail));

        // Delegate to the selected calamity's terminal-linked interceptor.
        Interception delegate = delegates.get(selected);
        if (delegate == null) {
            // Fallback: selected calamity has no delegate; run normal chain.
            return next.invoke(invocation);
        }
        return delegate.invoke(invocation);
    }
}
