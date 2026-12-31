package dev.realmframework.core;

import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

/**
 * Thrown when a peasant rebellion interrupts a besieged guild call.
 */
public class PeasantRebellionException extends RealmDispute {

    public PeasantRebellionException(String guildDisplayName, String technicalDetail) {
        super(new RealmDiagnostic(
                DiagnosticCodes.CAL_PEASANT_REBELLION,
                Severity.WARN,
                technicalDetail,
                "The peasants have risen against " + guildDisplayName
                        + " and cast the request into the mud.",
                "Quell the unrest: set realm.calamities.peasant-rebellion.probability=0 (or lower "
                        + "realm.calamities.peasant-rebellion.severity), or wait for the mob to disperse."));
    }
}
