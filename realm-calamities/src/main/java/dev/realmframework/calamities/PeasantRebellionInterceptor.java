package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.PeasantRebellionException;

import java.time.Clock;

/**
 * Interception link that rolls for a peasant rebellion on every covered call. On a hit the ledger
 * records {@code TRIGGERED} and the call fails with {@link PeasantRebellionException}.
 */
final class PeasantRebellionInterceptor extends RollingCalamityInterceptor {

    PeasantRebellionInterceptor(long seed, double baseProbability, double severity,
                                double effectiveProbability, Class<?> beanClass,
                                String guildDisplayName, CalamityCallCounters counters,
                                Interception next, BoundedCalamityLedger ledger, Clock clock) {
        super(seed, Calamity.PEASANT_REBELLION, baseProbability, severity, effectiveProbability,
                beanClass, guildDisplayName, counters, next, ledger, clock);
    }

    @Override
    CalamityLedger.Outcome hitOutcome() {
        return CalamityLedger.Outcome.TRIGGERED;
    }

    @Override
    String detail(CalamityRoll.Decision decision, String signature, long callIndex,
                  double activeProbability, double winterFactor) {
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        if (decision.fires()) {
            return "Peasant rebellion triggered for " + signature + " at call #" + callIndex
                    + " (probability " + activeProbability + winterNote + ").";
        }
        return "No peasant rebellion for " + signature + " at call #" + callIndex
                + " (roll " + decision.roll() + ", probability " + activeProbability + winterNote + ").";
    }

    @Override
    void onHit(CalamityRoll.Decision decision, String signature, long callIndex, String detail,
               double winterFactor) {
        throw new PeasantRebellionException(guildDisplayName, detail);
    }
}
