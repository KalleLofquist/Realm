package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = {Calamity.PLAGUE, Calamity.PEASANT_REBELLION})
public class MultiCalamityGuild {

    public String work(String value) {
        return "multi:" + value;
    }
}
