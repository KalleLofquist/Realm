package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.PEASANT_REBELLION)
public class PeasantFixtureGuild {

    public String toil(String value) {
        return "toil:" + value;
    }
}
