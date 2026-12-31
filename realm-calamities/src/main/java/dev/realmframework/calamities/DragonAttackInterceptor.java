package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Interception link that rolls for a dragon attack on every covered call. Decisions are
 * deterministic per (seed, method signature, per-method call index).
 *
 * <p>For sequential calls the decision sequence is deterministic. Call indices are assigned
 * atomically per method signature, so N concurrent calls use each index in 0..N-1 exactly once
 * and the count of decisions is deterministic; which concurrent request receives which index
 * follows thread scheduling.
 *
 * <p>When constructed by the {@link CalamityEngine}, every covered call appends a
 * {@link CalamityLedger.Entry} (hits and misses) and uses a shared per-instance
 * {@link CalamityCallCounters}; the legacy public constructor keeps its own per-instance
 * counters and writes no ledger entries.
 */
public final class DragonAttackInterceptor implements Interception {

    private final long seed;
    private final double probability;
    private final double baseProbability;
    private final double severity;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final Interception next;
    private final ConcurrentMap<String, AtomicLong> callCounters = new ConcurrentHashMap<>();
    private final CalamityCallCounters sharedCounters;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;

    /**
     * Creates a dragon-attack link with its own per-instance call counters and no ledger logging.
     * {@code probability} is the effective probability used for the decision.
     */
    public DragonAttackInterceptor(long seed, double probability, Class<?> beanClass,
                                   String guildDisplayName, Interception next) {
        this.seed = seed;
        this.probability = probability;
        this.baseProbability = probability;
        this.severity = 1.0;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.next = Objects.requireNonNull(next, "next");
        this.sharedCounters = null;
        this.ledger = null;
        this.clock = null;
    }

    /** Engine constructor: shared per-instance counters, severity metadata and ledger logging. */
    DragonAttackInterceptor(long seed, double baseProbability, double severity, double effectiveProbability,
                            Class<?> beanClass, String guildDisplayName, CalamityCallCounters counters,
                            Interception next, BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.baseProbability = baseProbability;
        this.severity = severity;
        this.probability = effectiveProbability;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.sharedCounters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (UnderSiegeInspector.covers(beanClass, method, Calamity.DRAGON_ATTACK)) {
            String signature = DragonAttack.signatureOf(method);
            long callIndex = sharedCounters != null
                    ? sharedCounters.next(Calamity.DRAGON_ATTACK, signature)
                    : callCounters.computeIfAbsent(signature, ignored -> new AtomicLong()).getAndIncrement();
            // Scale effective probability by winter effect factor if winter is active for this bean.
            double winterFactor = WinterContext.findFor(beanClass);
            double activeProbability = (winterFactor >= 0.0)
                    ? Math.min(1.0, Math.max(0.0, probability * winterFactor))
                    : probability;
            DragonAttack.Decision decision = DragonAttack.decide(seed, signature, callIndex, activeProbability);
            if (ledger != null) {
                String detail = detail(decision, signature, callIndex, activeProbability, winterFactor);
                ledger.record(new CalamityLedger.Entry(
                        clock.instant(),
                        seed,
                        Calamity.DRAGON_ATTACK,
                        guildDisplayName,
                        signature,
                        callIndex,
                        baseProbability,
                        severity,
                        decision.roll(),
                        decision.fires()
                                ? CalamityLedger.Outcome.TRIGGERED
                                : CalamityLedger.Outcome.NOT_TRIGGERED,
                        detail));
            }
            if (decision.fires()) {
                throw new DragonAttackException(guildDisplayName,
                        detail(decision, signature, callIndex, activeProbability, winterFactor));
            }
        }
        return next.invoke(invocation);
    }

    private String detail(DragonAttack.Decision decision, String signature, long callIndex,
                          double activeProbability, double winterFactor) {
        String winterNote = winterFactor >= 0.0
                ? ", winterRamp=" + String.format("%.2f", winterFactor) : "";
        if (decision.fires()) {
            return "Dragon attack triggered for " + signature + " at call #" + callIndex
                    + " (probability " + activeProbability + winterNote + ").";
        }
        return "No dragon attack for " + signature + " at call #" + callIndex
                + " (roll " + decision.roll() + ", probability " + activeProbability + winterNote + ").";
    }
}
