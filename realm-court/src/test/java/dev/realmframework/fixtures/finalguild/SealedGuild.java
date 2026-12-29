package dev.realmframework.fixtures.finalguild;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public final class SealedGuild {

    public SealedGuild() {
    }

    public String declare() {
        return "sealed";
    }
}
