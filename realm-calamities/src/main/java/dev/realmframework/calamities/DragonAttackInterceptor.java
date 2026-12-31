package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.DragonAttackException;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Invocation;
import dev.realmframework.core.calamity.UnderSiegeInspector;

import java.lang.reflect.Method;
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
 */
public final class DragonAttackInterceptor implements Interception {

    private final long seed;
    private final double probability;
    private final Class<?> beanClass;
    private final String guildDisplayName;
    private final Interception next;
    private final ConcurrentMap<String, AtomicLong> callCounters = new ConcurrentHashMap<>();

    public DragonAttackInterceptor(long seed, double probability, Class<?> beanClass,
                                   String guildDisplayName, Interception next) {
        this.seed = seed;
        this.probability = probability;
        this.beanClass = Objects.requireNonNull(beanClass, "beanClass");
        this.guildDisplayName = Objects.requireNonNull(guildDisplayName, "guildDisplayName");
        this.next = Objects.requireNonNull(next, "next");
    }

    @Override
    public Object invoke(Invocation invocation) throws Throwable {
        Method method = invocation.method();
        if (UnderSiegeInspector.covers(beanClass, method, Calamity.DRAGON_ATTACK)) {
            String signature = DragonAttack.signatureOf(method);
            long callIndex = callCounters.computeIfAbsent(signature, ignored -> new AtomicLong()).getAndIncrement();
            if (DragonAttack.fires(seed, signature, callIndex, probability)) {
                throw new DragonAttackException(
                        guildDisplayName,
                        "Dragon attack triggered for " + signature + " at call #" + callIndex
                                + " (probability " + probability + ").");
            }
        }
        return next.invoke(invocation);
    }
}
