package dev.realmframework.fixtures.finalmethod;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
public class FinalMethodGuild {

    public FinalMethodGuild() {
    }

    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    public final String sealedMethod() {
        return "sealed";
    }

    public String openMethod() {
        return "open";
    }
}
