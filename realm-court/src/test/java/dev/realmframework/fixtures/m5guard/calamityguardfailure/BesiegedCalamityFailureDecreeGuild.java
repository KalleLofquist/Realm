package dev.realmframework.fixtures.m5guard.calamityguardfailure;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class BesiegedCalamityFailureDecreeGuild {

    @RoyalDecree(path = "/calamity-failure/attack")
    public Map<String, Object> attack() {
        return Map.of("status", "survived");
    }
}
