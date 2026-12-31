package dev.realmframework.core;

import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;

/**
 * Thrown when a bandit raid cuts the dependency road between two Guilds and the consumer tries
 * to cross it.
 */
public class BanditRaidException extends RealmDispute {

    public BanditRaidException(String consumerDisplayName, String dependencyDisplayName) {
        this(consumerDisplayName, dependencyDisplayName,
                "Bandit raid cut the dependency edge from " + consumerDisplayName + " to "
                        + dependencyDisplayName + ".");
    }

    public BanditRaidException(String consumerDisplayName, String dependencyDisplayName,
                               String technicalDetail) {
        super(new RealmDiagnostic(
                DiagnosticCodes.CAL_BANDIT_RAID,
                Severity.WARN,
                technicalDetail,
                "Bandits have cut the road between " + consumerDisplayName + " and "
                        + dependencyDisplayName + "; the request could not pass.",
                "The road between Guilds was cut by bandits: lower "
                        + "realm.calamities.bandit-raid.probability or realm.calamities.bandit-raid.severity, "
                        + "set realm.calamities.bandit-raid.probability=0 to keep the roads open, "
                        + "or wait for the bandits to move on."));
    }
}
