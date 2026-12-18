package dev.realmframework.core;

import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.RealmDiagnostic;

/**
 * Base exception for every failure the realm reports. Carries a greppable diagnostic.
 */
public class RealmDispute extends RuntimeException {

    private final RealmDiagnostic diagnostic;

    public RealmDispute(RealmDiagnostic diagnostic) {
        super(render(diagnostic));
        this.diagnostic = diagnostic;
    }

    public RealmDispute(RealmDiagnostic diagnostic, Throwable cause) {
        super(render(diagnostic), cause);
        this.diagnostic = diagnostic;
    }

    public RealmDiagnostic diagnostic() {
        return diagnostic;
    }

    private static String render(RealmDiagnostic diagnostic) {
        return new Advisor().render(diagnostic);
    }
}
