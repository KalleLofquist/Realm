package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Interception link implementing Winter Is Coming: a gradual ramp-based degradation that adds
 * latency to covered calls and scales downstream calamity probabilities/delays proportionally to
 * how long the realm has been running.
 *
 * <p>The ramp factor {@code clamp(elapsed / rampMillis, 0, 1)} grows linearly from 0 at boot to
 * 1 at {@code rampMillis} milliseconds after boot. The effective winter factor is
 * {@code severity × rampFactor} (clamped to [0, 1]). Every covered call sleeps for
 * {@code min(maxDelayMillis, round(delayMillis × winterEffectFactor))} milliseconds (if > 0),
 * records a {@link CalamityLedger.Outcome#RAMPED} entry and pushes a {@link WinterContext} so
 * downstream calamity interceptors on the same bean can scale their effective probabilities.
 *
 * <p>Chain position: immediately after {@link BanditIncomingEdgeGuard}, before all other calamity
 * links.
 */
final class WinterInterceptor implements Interception {

    private final long seed;
    private final double severity;
    private final long rampMillis;
    private final long delayMillis;
    private final long maxDelayMillis;
    private final Instant bootInstant;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final CalamityCallCounters counters;
    private final Interception next;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;

    WinterInterceptor(long seed, double severity, long rampMillis, long delayMillis,
                      long maxDelayMillis, Instant bootInstant, Class<?> beanClass,
                      String guildDisplayName, CalamityCallCounters counters,
                      Interception next, BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.severity = severity;
        this.rampMillis = rampMillis;
        this.delayMillis = delayMillis;
        this.maxDelayMillis = maxDelayMillis;
        this.bootInstant = Objects.requireNonNull(bootInstant, "bootInstant");
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (!UnderSiegeInspector.covers(beanClass, method, Calamity.WINTER_IS_COMING)) {
            return next.invoke(invocation);
        }

        // Compute ramp factor and effect factor at call time.
        long nowMillis = clock.millis();
        long elapsed = Math.max(0L, nowMillis - bootInstant.toEpochMilli());
        double rampFactor = clamp((double) elapsed / (double) rampMillis, 0.0, 1.0);
        double winterEffectFactor = clamp(severity * rampFactor, 0.0, 1.0);

        // Sleep for effective delay if > 0.
        long effectiveDelay = Math.min(maxDelayMillis, Math.round(delayMillis * winterEffectFactor));
        if (effectiveDelay > 0L) {
            try {
                Thread.sleep(effectiveDelay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        // Record ledger entry.
        String signature = DragonAttack.signatureOf(method);
        long callIndex = counters.next(Calamity.WINTER_IS_COMING, signature);
        String detail = "Winter is coming for " + signature + " at call #" + callIndex
                + " (rampFactor=" + String.format("%.4f", rampFactor)
                + ", winterEffectFactor=" + String.format("%.4f", winterEffectFactor)
                + ", effectiveDelay=" + effectiveDelay + " ms"
                + ", severity=" + severity + ").";
        ledger.record(new CalamityLedger.Entry(
                clock.instant(),
                seed,
                Calamity.WINTER_IS_COMING,
                guildDisplayName,
                signature,
                callIndex,
                1.0,
                severity,
                1.0,
                CalamityLedger.Outcome.RAMPED,
                detail));

        // Push winter context so downstream calamities on this bean can scale.
        WinterContext.push(new WinterContext.Entry(winterEffectFactor, beanClass, method));
        try {
            return next.invoke(invocation);
        } finally {
            WinterContext.pop();
        }
    }

    private static double clamp(double value, double min, double max) {
        if (value <= min) return min;
        if (value >= max) return max;
        return value;
    }
}
