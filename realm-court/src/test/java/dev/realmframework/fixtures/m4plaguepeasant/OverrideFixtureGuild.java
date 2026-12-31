package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class OverrideFixtureGuild {

    @UnderSiege(calamities = Calamity.PEASANT_REBELLION)
    public String rebel(String value) {
        return "rebel:" + value;
    }

    public String dragon(String value) {
        return "dragon:" + value;
    }
}
