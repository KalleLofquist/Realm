package dev.realmframework.fixtures.contract;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Guild that overrides the {@code Object} contract methods and is fully besieged by dragons.
 * Used to prove that {@code toString}/{@code hashCode}/{@code equals} always bypass the
 * interception chain (roadmap: "Always delegate equals/hashCode/toString straight through").
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class ContractGuild {

    public ContractGuild() {
    }

    public String ping() {
        return "pong";
    }

    @Override
    public String toString() {
        return "ContractGuild[pingable]";
    }

    @Override
    public int hashCode() {
        return 0x5EED;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ContractGuild;
    }
}
