package dev.realmframework.fixtures.m5metrics.calamity;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class BesiegedMetricsDecreeGuild {

    @RoyalDecree(path = "/besieged/ping")
    public Map<String, Object> ping() {
        return Map.of("status", "alive");
    }
}
