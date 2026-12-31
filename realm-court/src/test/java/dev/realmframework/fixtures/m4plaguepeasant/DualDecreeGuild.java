package dev.realmframework.fixtures.m4plaguepeasant;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

@Guild
@UnderSiege(calamities = {Calamity.DRAGON_ATTACK, Calamity.PEASANT_REBELLION})
public class DualDecreeGuild {

    @RoyalDecree(path = "/dual", method = HttpMethod.GET)
    public Map<String, String> both() {
        return Map.of("status", "ok");
    }
}
