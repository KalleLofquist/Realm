package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.DisplayNames;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Objects;
import java.util.Set;

/**
 * Outgoing bandit-raid link for a consumer Guild. On a covered call it rolls deterministically;
 * on a hit it selects one direct dependency edge and marks it cut on the current thread for the
 * duration of the invocation (always cleared in a {@code finally} block).
 */
final class BanditOutgoingInterceptor implements Interception {

    private final long seed;
    private final double baseProbability;
    private final double severity;
    private final double effectiveProbability;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final Set<Class<?>> dependencies;
    private final CalamityCallCounters counters;
    private final Interception next;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;

    BanditOutgoingInterceptor(long seed, double baseProbability, double severity,
                              double effectiveProbability, Class<?> beanClass,
                              String guildDisplayName, Set<Class<?>> dependencies,
                              CalamityCallCounters counters, Interception next,
                              BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.baseProbability = baseProbability;
        this.severity = severity;
        this.effectiveProbability = effectiveProbability;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.dependencies = Objects.requireNonNull(dependencies, "dependencies");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (!UnderSiegeInspector.covers(beanClass, method, Calamity.BANDIT_RAID)) {
            return next.invoke(invocation);
        }
        String signature = DragonAttack.signatureOf(method);
        long callIndex = counters.next(Calamity.BANDIT_RAID, signature);
        // Scale effective probability by winter effect factor if winter is active for this bean.
        double winterFactor = WinterContext.findFor(beanClass);
        double activeProbability = (winterFactor >= 0.0)
                ? Math.min(1.0, Math.max(0.0, effectiveProbability * winterFactor))
                : effectiveProbability;
        CalamityRoll.Decision decision = BanditRaid.decide(seed, signature, callIndex, activeProbability);
        Class<?> selected = null;
        if (decision.fires() && !dependencies.isEmpty()) {
            selected = BanditRaid.selectDependency(seed, signature, callIndex, dependencies);
        }
        String detail = detail(decision, selected, signature, callIndex, activeProbability, winterFactor);
        ledger.record(new CalamityLedger.Entry(
                clock.instant(),
                seed,
                Calamity.BANDIT_RAID,
                guildDisplayName,
                signature,
                callIndex,
                baseProbability,
                severity,
                decision.roll(),
                selected == null ? CalamityLedger.Outcome.NOT_TRIGGERED
                        : CalamityLedger.Outcome.EDGE_CUT,
                detail));
        if (selected == null) {
            return next.invoke(invocation);
        }
        BanditEdgeContext.push(new BanditEdgeContext.EdgeCut(
                beanClass, selected, guildDisplayName, DisplayNames.of(selected), decision.roll()));
        try {
            return next.invoke(invocation);
        } finally {
            BanditEdgeContext.pop();
        }
    }

    private String detail(CalamityRoll.Decision decision, Class<?> selected, String signature,
                          long callIndex, double activeProbability, double winterFactor) {
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        if (selected != null) {
            String edge = guildDisplayName + " -> " + DisplayNames.of(selected);
            return "Bandit raid cut the road " + edge + " for " + signature + " at call #"
                    + callIndex + " (probability " + activeProbability + winterNote + ").";
        }
        if (decision.fires()) {
            return "Bandit raid for " + signature + " at call #" + callIndex
                    + " had no direct Guild dependency edge to cut (probability "
                    + activeProbability + winterNote + ").";
        }
        return "No bandit raid for " + signature + " at call #" + callIndex
                + " (roll " + decision.roll() + ", probability " + activeProbability + winterNote + ").";
    }
}
