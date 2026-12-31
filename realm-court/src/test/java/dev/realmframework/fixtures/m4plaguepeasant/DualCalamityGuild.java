package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = {Calamity.DRAGON_ATTACK, Calamity.PEASANT_REBELLION})
public class DualCalamityGuild {

    public String work(String value) {
        return "dual:" + value;
    }
}
