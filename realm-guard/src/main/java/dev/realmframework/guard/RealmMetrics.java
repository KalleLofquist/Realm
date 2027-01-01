package dev.realmframework.guard;

import dev.realmframework.core.CalamityLedger;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Thread-safe in-memory request metrics collector with a snapshot of the realm's calamity ledger.
 *
 * <p>Every request handled by the Royal Court is recorded once with its HTTP method, its final
 * response status and a stable route label:
 * <ul>
 *   <li>matched routes use {@code METHOD /pattern}, for example {@code GET /treasury/{id}};</li>
 *   <li>built-in framework endpoints use {@code METHOD} plus their exact path, for example
 *       {@code GET /realm/health};</li>
 *   <li>unmatched paths, wrong methods for unknown routes, malformed paths, oversized bodies and
 *       unexpected failures use the stable label {@value #UNMATCHED_ROUTE}. Raw request paths are
 *       never used as labels, so cardinality stays bounded by the registered route patterns.</li>
 * </ul>
 *
 * <p>Counters live in a {@link ConcurrentHashMap} of {@link LongAdder}s; {@link #snapshot()}
 * returns immutable records with sorted, unmodifiable maps. The calamity section is computed at
 * snapshot time from the realm's {@link CalamityLedger} ({@link CalamityLedger#entries()} and
 * {@link CalamityLedger#overflowCount()}) using stable enum names as keys.
 */
public final class RealmMetrics {

    /** Stable route label for requests that do not match a registered route. */
    public static final String UNMATCHED_ROUTE = "UNMATCHED";

    private static final String UNKNOWN_METHOD = "UNKNOWN";

    /** Request counters captured at snapshot time. */
    public record RequestMetrics(
            long total,
            Map<String, Long> byMethod,
            Map<String, Long> byStatus,
            Map<String, Long> byRoute) {
    }

    /** Calamity ledger summary captured at snapshot time. */
    public record CalamityMetrics(
            long entries,
            long overflow,
            Map<String, Long> byCalamity,
            Map<String, Long> byOutcome) {
    }

    /** An immutable snapshot of the request metrics and the calamity ledger summary. */
    public record Snapshot(RequestMetrics requests, CalamityMetrics calamities) {
    }

    private final CalamityLedger ledger;
    private final AtomicLong total = new AtomicLong();
    private final ConcurrentMap<String, LongAdder> byMethod = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, LongAdder> byStatus = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, LongAdder> byRoute = new ConcurrentHashMap<>();

    /**
     * Creates a collector backed by the given calamity ledger.
     *
     * @param ledger the realm's calamity ledger; never {@code null}
     */
    public RealmMetrics(CalamityLedger ledger) {
        this.ledger = Objects.requireNonNull(ledger, "ledger");
    }

    /**
     * Records one handled request.
     *
     * @param method the HTTP method; normalized to upper case, null or blank becomes
     *               {@code UNKNOWN}
     * @param route  the stable route label ({@code METHOD /pattern} or
     *               {@value #UNMATCHED_ROUTE}); null or blank becomes {@value #UNMATCHED_ROUTE}
     * @param status the final HTTP status code
     */
    public void record(String method, String route, int status) {
        String methodKey = normalizeMethod(method);
        String routeKey = route == null || route.isBlank() ? UNMATCHED_ROUTE : route;
        String statusKey = Integer.toString(status);
        total.incrementAndGet();
        increment(byMethod, methodKey);
        increment(byStatus, statusKey);
        increment(byRoute, routeKey);
    }

    /**
     * Returns an immutable snapshot of the request metrics and the current calamity ledger
     * summary. Request maps are sorted by key for deterministic output.
     */
    public Snapshot snapshot() {
        return new Snapshot(requestSnapshot(), calamitySnapshot());
    }

    private RequestMetrics requestSnapshot() {
        return new RequestMetrics(
                total.get(),
                frozen(byMethod),
                frozen(byStatus),
                frozen(byRoute));
    }

    private CalamityMetrics calamitySnapshot() {
        List<CalamityLedger.Entry> entries = ledger.entries();
        Map<String, LongAdder> calamityCounts = new TreeMap<>();
        Map<String, LongAdder> outcomeCounts = new TreeMap<>();
        for (CalamityLedger.Entry entry : entries) {
            calamityCounts.computeIfAbsent(entry.calamity().name(), ignored -> new LongAdder()).increment();
            outcomeCounts.computeIfAbsent(entry.outcome().name(), ignored -> new LongAdder()).increment();
        }
        return new CalamityMetrics(
                entries.size(),
                ledger.overflowCount(),
                frozen(calamityCounts),
                frozen(outcomeCounts));
    }

    private static void increment(ConcurrentMap<String, LongAdder> counts, String key) {
        counts.computeIfAbsent(key, ignored -> new LongAdder()).increment();
    }

    private static Map<String, Long> frozen(Map<String, LongAdder> counts) {
        Map<String, Long> sorted = new TreeMap<>();
        for (Map.Entry<String, LongAdder> entry : counts.entrySet()) {
            sorted.put(entry.getKey(), entry.getValue().sum());
        }
        return Collections.unmodifiableMap(sorted);
    }

    private static String normalizeMethod(String method) {
        if (method == null) {
            return UNKNOWN_METHOD;
        }
        String trimmed = method.trim();
        if (trimmed.isEmpty()) {
            return UNKNOWN_METHOD;
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }
}
