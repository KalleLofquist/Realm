package dev.realmframework.core;

import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

/**
 * Thrown when a besieged guild refuses a call because its bounded capacity is exhausted and the
 * wait queue is full (or the caller's wait timed out).
 */
public class FamineException extends RealmDispute {

    public FamineException(String guildDisplayName, String technicalDetail) {
        super(new RealmDiagnostic(
                DiagnosticCodes.CAL_FAMINE,
                Severity.WARN,
                technicalDetail,
                "The granaries of " + guildDisplayName
                        + " are empty; the Guild can take no more petitioners.",
                "Ease the famine: raise realm.calamities.famine.capacity or "
                        + "realm.calamities.famine.queue, increase realm.calamities.famine.wait-millis, "
                        + "lower realm.calamities.famine.severity, or wait for the granaries to refill."));
    }
}
