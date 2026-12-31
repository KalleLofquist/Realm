package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Objects;

/**
 * Shared mechanics for rolling calamity links: checks the resolved {@code @UnderSiege} coverage,
 * hands out an independent per-calamity call index, rolls deterministically against the effective
 * probability, appends a ledger entry (hit or miss) and lets subclasses act on a hit.
 *
 * <p>A link that is not declared for the resolved {@code @UnderSiege} passes straight through
 * without incrementing any counter or logging a ledger entry.
 */
abstract class RollingCalamityInterceptor implements Interception {

    final long seed;
    final Calamity calamity;
    final double baseProbability;
    final double severity;
    final double effectiveProbability;
    final Class<?> beanClass;
    final String guildDisplayName;
    final CalamityCallCounters counters;
    final Interception next;
    final BoundedCalamityLedger ledger;
    final Clock clock;

    RollingCalamityInterceptor(long seed, Calamity calamity, double baseProbability, double severity,
                               double effectiveProbability, Class<?> beanClass, String guildDisplayName,
                               CalamityCallCounters counters, Interception next,
                               BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.calamity = Objects.requireNonNull(calamity, "calamity");
        this.baseProbability = baseProbability;
        this.severity = severity;
        this.effectiveProbability = effectiveProbability;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public final Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (UnderSiegeInspector.covers(beanClass, method, calamity)) {
            String signature = DragonAttack.signatureOf(method);
            long callIndex = counters.next(calamity, signature);
            // Scale effective probability by winter effect factor if winter is active for this bean.
            double winterFactor = WinterContext.findFor(beanClass);
            double activeProbability = (winterFactor >= 0.0)
                    ? Math.min(1.0, Math.max(0.0, effectiveProbability * winterFactor))
                    : effectiveProbability;
            CalamityRoll.Decision decision = CalamityRoll.decide(
                    seed, calamity, signature, callIndex, activeProbability);
            String detail = detail(decision, signature, callIndex, activeProbability, winterFactor);
            ledger.record(new CalamityLedger.Entry(
                    clock.instant(),
                    seed,
                    calamity,
                    guildDisplayName,
                    signature,
                    callIndex,
                    baseProbability,
                    severity,
                    decision.roll(),
                    decision.fires() ? hitOutcome() : CalamityLedger.Outcome.NOT_TRIGGERED,
                    detail));
            if (decision.fires()) {
                onHit(decision, signature, callIndex, detail, winterFactor);
            }
        }
        return next.invoke(invocation);
    }

    /** The ledger outcome recorded when the roll hits. */
    abstract CalamityLedger.Outcome hitOutcome();

    /**
     * Human-readable ledger detail for the decision. The winter factor is {@code -1.0} when
     * no winter context is active.
     */
    abstract String detail(CalamityRoll.Decision decision, String signature, long callIndex,
                           double activeProbability, double winterFactor);

    /**
     * Acts on a hit after the ledger entry has been appended. The winter factor is {@code -1.0}
     * when no winter context is active.
     */
    abstract void onHit(CalamityRoll.Decision decision, String signature, long callIndex,
                        String detail, double winterFactor) throws Throwable;
}
