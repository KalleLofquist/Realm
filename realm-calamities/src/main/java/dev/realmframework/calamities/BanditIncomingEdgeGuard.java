package dev.realmframework.calamities;

import dev.realmframework.core.BanditRaidException;
import dev.realmframework.core.Calamity;
import dev.realmframework.core.CalamityLedger;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Objects;

/**
 * Outermost guard for a dependency Guild that is the target of at least one bandit edge.
 * It sits outermost in the dependency's chain: while an active outgoing bandit cut targets this
 * bean class on the current thread, any intercepted call fails with {@link BanditRaidException}
 * and records an {@code EDGE_CUT} ledger entry. Calls with no active cut edge pass straight through,
 * regardless of the dependency's own annotations.
 */
final class BanditIncomingEdgeGuard implements Interception {

    private final long seed;
    private final double baseProbability;
    private final double severity;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final CalamityCallCounters counters;
    private final Interception next;
    private final BoundedCalamityLedger ledger;
    private final Clock clock;

    BanditIncomingEdgeGuard(long seed, double baseProbability, double severity, Class<?> beanClass,
                            String guildDisplayName, CalamityCallCounters counters,
                            Interception next, BoundedCalamityLedger ledger, Clock clock) {
        this.seed = seed;
        this.baseProbability = baseProbability;
        this.severity = severity;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.counters = Objects.requireNonNull(counters, "counters");
        this.next = Objects.requireNonNull(next, "next");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        BanditEdgeContext.EdgeCut cut = BanditEdgeContext.findCutTo(beanClass);
        if (cut == null) {
            return next.invoke(invocation);
        }
        Method method = invocation.method();
        String signature = DragonAttack.signatureOf(method);
        long callIndex = counters.next(Calamity.BANDIT_RAID, signature);
        String detail = "Bandit raid cut the road " + cut.label() + "; " + guildDisplayName
                + " could not be reached via " + signature + " at call #" + callIndex
                + " (probability " + baseProbability + " base, severity " + severity + ").";
        ledger.record(new CalamityLedger.Entry(
                clock.instant(),
                seed,
                Calamity.BANDIT_RAID,
                guildDisplayName,
                signature,
                callIndex,
                baseProbability,
                severity,
                cut.roll(),
                CalamityLedger.Outcome.EDGE_CUT,
                detail));
        throw new BanditRaidException(cut.consumerDisplayName(), cut.dependencyDisplayName(), detail);
    }
}
