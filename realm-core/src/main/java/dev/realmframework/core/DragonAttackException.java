package dev.realmframework.core;

import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;

/**
 * Thrown when a dragon attack interrupts a besieged guild call.
 */
public class DragonAttackException extends RealmDispute {

    public DragonAttackException(String guildDisplayName, String technicalDetail) {
        super(new RealmDiagnostic(
                DiagnosticCodes.CAL_DRAGON_ATTACK,
                dev.realmframework.core.diagnostics.Severity.WARN,
                technicalDetail,
                "A dragon has descended upon " + guildDisplayName + " and reduced the request to ash.",
                "Wait for the dragon to leave, or set realm.calamities.dragon-attack.probability=0 to clear the skies."));
    }
}
