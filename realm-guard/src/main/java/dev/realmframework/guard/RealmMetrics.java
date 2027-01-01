package dev.realmframework.guard;

import dev.realmframework.core.CalamityLedger;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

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
 * <p>Recording and snapshotting share one lock, so every snapshot is internally consistent:
 * {@code total} always equals the sum of {@code byMethod}, {@code byStatus} and {@code byRoute}.
 * {@link #snapshot()} returns immutable records with sorted, unmodifiable maps. The calamity
 * section is computed at snapshot time from the realm's {@link CalamityLedger}
 * ({@link CalamityLedger#entries()} and {@link CalamityLedger#overflowCount()}) using stable enum
 * names as keys.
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
    private final Object lock = new Object();
    private long total;
    private final Map<String, Long> byMethod = new HashMap<>();
    private final Map<String, Long> byStatus = new HashMap<>();
    private final Map<String, Long> byRoute = new HashMap<>();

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
        synchronized (lock) {
            total++;
            increment(byMethod, methodKey);
            increment(byStatus, statusKey);
            increment(byRoute, routeKey);
        }
    }

    /**
     * Returns an immutable snapshot of the request metrics and the current calamity ledger
     * summary. Request maps are sorted by key for deterministic output.
     */
    public Snapshot snapshot() {
        return new Snapshot(requestSnapshot(), calamitySnapshot());
    }

    private RequestMetrics requestSnapshot() {
        synchronized (lock) {
            return new RequestMetrics(
                    total,
                    Collections.unmodifiableMap(new TreeMap<>(byMethod)),
                    Collections.unmodifiableMap(new TreeMap<>(byStatus)),
                    Collections.unmodifiableMap(new TreeMap<>(byRoute)));
        }
    }

    private CalamityMetrics calamitySnapshot() {
        List<CalamityLedger.Entry> entries = ledger.entries();
        Map<String, Long> calamityCounts = new TreeMap<>();
        Map<String, Long> outcomeCounts = new TreeMap<>();
        for (CalamityLedger.Entry entry : entries) {
            calamityCounts.merge(entry.calamity().name(), 1L, Long::sum);
            outcomeCounts.merge(entry.outcome().name(), 1L, Long::sum);
        }
        return new CalamityMetrics(
                entries.size(),
                ledger.overflowCount(),
                Collections.unmodifiableMap(calamityCounts),
                Collections.unmodifiableMap(outcomeCounts));
    }

    private static void increment(Map<String, Long> counts, String key) {
        counts.merge(key, 1L, Long::sum);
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
