package dev.realmframework.core.diagnostics;

import java.io.PrintStream;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Minimal diagnostic facility for M0: records every diagnostic and renders it through the
 * {@link Advisor}.
 *
 * <p>The recorded list is capped at {@value #MAX_RECORDED} entries to prevent unbounded growth
 * in long-running servers. Once the cap is reached, new entries are still printed and delivered
 * to listeners, but are not added to the recorded list.
 */
public final class Diagnostics {

    /** Maximum number of diagnostics retained in the recorded list. */
    public static final int MAX_RECORDED = 1000;

    private final List<RealmDiagnostic> recorded = new CopyOnWriteArrayList<>();
    private final List<Consumer<RealmDiagnostic>> listeners = new CopyOnWriteArrayList<>();
    private final Advisor advisor;
    private final PrintStream out;

    /** Creates a Diagnostics instance that writes to {@code System.out}. */
    public Diagnostics() {
        this(new Advisor(), System.out);
    }

    /**
     * Creates a Diagnostics instance that writes to the supplied {@code out} stream.
     * Pass {@code PrintStream.nullOutputStream()} to suppress output entirely.
     */
    public Diagnostics(Advisor advisor, PrintStream out) {
        this.advisor = Objects.requireNonNull(advisor, "advisor");
        this.out = Objects.requireNonNull(out, "out");
    }

    public void emit(RealmDiagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        if (recorded.size() < MAX_RECORDED) {
            recorded.add(diagnostic);
        }
        out.println(advisor.render(diagnostic));
        out.flush();
        for (Consumer<RealmDiagnostic> listener : listeners) {
            listener.accept(diagnostic);
        }
    }

    public List<RealmDiagnostic> recorded() {
        return List.copyOf(recorded);
    }
}
