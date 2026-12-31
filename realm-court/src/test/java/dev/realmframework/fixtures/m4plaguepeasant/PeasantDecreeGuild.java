package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

@Guild
@UnderSiege(calamities = Calamity.PEASANT_REBELLION)
public class PeasantDecreeGuild {

    @RoyalDecree(path = "/peasant", method = HttpMethod.GET)
    public Map<String, String> toil() {
        return Map.of("status", "toiled");
    }
}
