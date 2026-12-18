package dev.realmframework.core.diagnostics;

/**
 * A greppable code, a technical cause, a medieval rendering and a remedy.
 */
public record RealmDiagnostic(
        String code,
        Severity severity,
        String technical,
        String medieval,
        String remedy) {
}
