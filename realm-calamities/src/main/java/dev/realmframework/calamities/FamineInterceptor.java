package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.FamineException;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Objects;

/**
 * Outermost interception link implementing Famine: bounded concurrent admission control per
 * proxied bean instance with a bounded wait queue.
 *
 * <p>A covered call with a free slot is admitted immediately and records {@code ADMITTED}; a call
 * that waits for a slot and is admitted records {@code QUEUED}; a call refused because the queue
 * is full, the wait timed out, or the wait was interrupted records {@code REFUSED} and throws
 * {@link FamineException}. A claimed slot is always released in a {@code finally} block after the
 * inner chain completes (normal return, business exception or inner calamity). Severity
 * {@code 0.0} disables Famine entirely: covered calls pass straight through with no admission
 * control, no call index and no ledger entry.
 */
final class FamineInterceptor implements Interception {

    private final long seed;
    private final int baseCapacity;
    private final double severity;
    private final long waitMillis;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final CalamityCallCounters counters;
    private final Interception next;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;
    private final FamineGate gate;

    FamineInterceptor(long seed, int baseCapacity, double severity, int queueCapacity, long waitMillis,
                      Class<?> beanClass, String guildDisplayName, CalamityCallCounters counters,
                      Interception next, BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.baseCapacity = baseCapacity;
        this.severity = severity;
        this.waitMillis = waitMillis;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
        int effectiveCapacity = Famine.effectiveCapacity(baseCapacity, severity);
        this.gate = effectiveCapacity > 0 ? new FamineGate(effectiveCapacity, queueCapacity) : null;
    }

    /**
     * Constructor for King's Madness delegation: reuses an existing {@link FamineGate} from the
     * primary FamineInterceptor so the per-bean slot counting is shared.
     */
    FamineInterceptor(long seed, int baseCapacity, double severity, long waitMillis,
                      Class<?> beanClass, String guildDisplayName, CalamityCallCounters counters,
                      Interception next, BoundedCalamityLedger ledger, Clock clock,
                      FamineGate sharedGate) {
        this.seed = seed;
        this.baseCapacity = baseCapacity;
        this.severity = severity;
        this.waitMillis = waitMillis;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.gate = sharedGate;
    }

    /** Returns the shared {@link FamineGate} for this interceptor, or {@code null} if Famine is disabled. */
    FamineGate gate() {
        return gate;
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (!UnderSiegeInspector.covers(beanClass, method, Calamity.FAMINE)) {
            return next.invoke(invocation);
        }
        // Scale famine severity by winter effect factor if winter is active for this bean.
        double winterFactor = WinterContext.findFor(beanClass);
        double activeSeverity = (winterFactor >= 0.0)
                ? Math.min(1.0, Math.max(0.0, severity * winterFactor))
                : severity;
        // If winter scaling reduced effective capacity to 0, bypass admission control.
        int effectiveCapacity = Famine.effectiveCapacity(baseCapacity, activeSeverity);
        if (gate == null || effectiveCapacity == 0) {
            return next.invoke(invocation);
        }
        String signature = DragonAttack.signatureOf(method);
        long callIndex = counters.next(Calamity.FAMINE, signature);
        FamineGate.Admission admission = gate.acquire(waitMillis);
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        String detail = detail(signature, callIndex, admission, winterNote);
        ledger.record(new CalamityLedger.Entry(
                clock.instant(),
                seed,
                Calamity.FAMINE,
                guildDisplayName,
                signature,
                callIndex,
                1.0,
                severity,
                1.0,
                admission.outcome(),
                detail));
        if (!admission.admitted()) {
            throw new FamineException(guildDisplayName, detail);
        }
        try {
            return next.invoke(invocation);
        } finally {
            gate.release();
        }
    }

    private String detail(String signature, long callIndex, FamineGate.Admission admission,
                          String winterNote) {
        String counts = "capacity " + admission.capacity()
                + ", active " + admission.active()
                + ", queued " + admission.queued()
                + ", wait " + admission.waitedMillis() + " ms of " + admission.waitMillis() + " ms"
                + winterNote;
        return switch (admission.outcome()) {
            case ADMITTED -> "Famine admitted " + signature + " at call #" + callIndex
                    + " immediately (" + counts + ").";
            case QUEUED -> "Famine queued " + signature + " at call #" + callIndex
                    + " then admitted (" + counts + ").";
            case REFUSED -> "Famine refused " + signature + " at call #" + callIndex
                    + " (" + admission.reason() + "; " + counts + ").";
            default -> throw new IllegalStateException("Unexpected Famine outcome " + admission.outcome());
        };
    }
}
