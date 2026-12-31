package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;

import java.time.Clock;

/**
 * Interception link that rolls for the plague on every covered call. On a hit the call is delayed
 * by the effective delay (base delay scaled by severity and capped by the realm maximum delay)
 * before continuing down the chain. An interrupted sleep restores the interrupt flag and
 * continues, so the plague is a safety rail rather than a way to wedge a thread.
 */
final class PlagueInterceptor extends RollingCalamityInterceptor {

    private final long baseDelayMillis;
    private final long maxDelayMillis;

    PlagueInterceptor(long seed, double baseProbability, double severity, double effectiveProbability,
                      long baseDelayMillis, long maxDelayMillis, Class<?> beanClass,
                      String guildDisplayName, CalamityCallCounters counters, Interception next,
                      BoundedCalamityLedger ledger, Clock clock) {
        super(seed, Calamity.PLAGUE, baseProbability, severity, effectiveProbability, beanClass,
                guildDisplayName, counters, next, ledger, clock);
        this.baseDelayMillis = baseDelayMillis;
        this.maxDelayMillis = maxDelayMillis;
    }

    @Override
    CalamityLedger.Outcome hitOutcome() {
        return CalamityLedger.Outcome.DELAYED;
    }

    @Override
    String detail(CalamityRoll.Decision decision, String signature, long callIndex,
                  double activeProbability, double winterFactor) {
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        if (decision.fires()) {
            return "Plague delayed " + signature + " at call #" + callIndex + " by " + delayMillis(winterFactor)
                    + " ms (probability " + activeProbability + winterNote + ").";
        }
        return "No plague for " + signature + " at call #" + callIndex
                + " (roll " + decision.roll() + ", probability " + activeProbability + winterNote + ").";
    }

    @Override
    void onHit(CalamityRoll.Decision decision, String signature, long callIndex, String detail,
               double winterFactor) {
        long delayMillis = delayMillis(winterFactor);
        if (delayMillis <= 0L) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private long delayMillis(double winterFactor) {
        double effectiveSeverity = winterFactor >= 0.0
                ? Math.min(1.0, Math.max(0.0, severity * winterFactor))
                : severity;
        return Plague.effectiveDelayMillis(baseDelayMillis, effectiveSeverity, maxDelayMillis);
    }
}
