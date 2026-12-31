package dev.realmframework.core;

import java.time.Instant;
import java.util.List;

/**
 * The calamity ledger: a bounded, thread-safe record of every calamity decision made by the
 * Realm. Entries are returned oldest-to-newest as an immutable snapshot and the ledger remains
 * readable before and after the Realm closes.
 */
public interface CalamityLedger {

    /** What a calamity did (or did not do) on a covered call. */
    enum Outcome {
        NOT_TRIGGERED,
        TRIGGERED,
        DELAYED,
        QUEUED,
        ADMITTED,
        REFUSED,
        SELECTED,
        EDGE_CUT,
        RAMPED
    }

    /**
     * One recorded calamity decision.
     *
     * @param timestamp       instant of the decision, from the Realm clock
     * @param seed            seed of fate used by the Realm
     * @param calamity        calamity that made the decision
     * @param guild           guild display name (for example "Treasury Guild")
     * @param methodSignature stable signature of the covered method
     * @param callIndex       per-method call index handed out for this decision
     * @param probability     base configured probability before severity scaling
     * @param severity        configured severity for the calamity
     * @param roll            deterministic roll in {@code [0, 1)} used for the decision
     * @param outcome         outcome of the decision
     * @param detail          human-readable detail for the decision
     */
    record Entry(
            Instant timestamp,
            long seed,
            Calamity calamity,
            String guild,
            String methodSignature,
            long callIndex,
            double probability,
            double severity,
            double roll,
            Outcome outcome,
            String detail) {
    }

    /**
     * Returns an immutable snapshot of the recorded entries, oldest first.
     */
    List<Entry> entries();

    /** Returns the number of entries currently retained. */
    int count();

    /** Returns the maximum number of entries retained before the oldest are dropped. */
    int capacity();

    /** Returns the total number of entries dropped because the ledger was full. */
    long overflowCount();

    /** Removes every entry and resets the overflow count. */
    void clear();
}
