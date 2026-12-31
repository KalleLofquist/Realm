package dev.realmframework.calamities;

/**
 * Famine configuration and capacity arithmetic. Famine is bounded admission control: a covered
 * call is admitted while a slot is free, waits in a bounded queue for a slot up to the configured
 * wait, and is refused with {@link dev.realmframework.core.FamineException} when no slot becomes
 * available.
 *
 * <p>Severity shrinks the base capacity: severity {@code 0.0} disables Famine entirely (no
 * admission control, no ledger entries); otherwise
 * {@code effectiveCapacity = max(1, round(baseCapacity - severity * (baseCapacity - 1)))}.
 * Severity {@code 1.0} shrinks the base capacity to {@code 1}; lower severity shrinks it less.
 */
public final class Famine {

    public static final String CAPACITY_PROPERTY = "realm.calamities.famine.capacity";
    public static final String QUEUE_PROPERTY = "realm.calamities.famine.queue";
    public static final String WAIT_MILLIS_PROPERTY = "realm.calamities.famine.wait-millis";

    public static final int DEFAULT_CAPACITY = 4;
    public static final int DEFAULT_QUEUE = 8;
    public static final long DEFAULT_WAIT_MILLIS = 1_000L;

    private Famine() {
    }

    /**
     * The effective concurrent capacity for a base capacity and severity. Returns {@code 0} when
     * severity is {@code 0.0}, meaning Famine is disabled.
     *
     * @param baseCapacity configured capacity, at least 1
     * @param severity configured severity in {@code [0.0, 1.0]}
     */
    public static int effectiveCapacity(int baseCapacity, double severity) {
        if (baseCapacity < 1) {
            throw new IllegalArgumentException("Famine capacity must be at least 1: " + baseCapacity);
        }
        if (!(severity >= 0.0 && severity <= 1.0)) {
            throw new IllegalArgumentException("Famine severity must be between 0.0 and 1.0: " + severity);
        }
        if (severity == 0.0) {
            return 0;
        }
        long shrunk = Math.round(baseCapacity - severity * (baseCapacity - 1));
        return (int) Math.max(1L, shrunk);
    }

    /** True when severity disables Famine entirely. */
    public static boolean disabled(double severity) {
        return severity == 0.0;
    }
}
