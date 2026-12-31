package dev.realmframework.fixtures.m4winter;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/** Guild covered by both WINTER_IS_COMING and DRAGON_ATTACK. */
@Guild
@UnderSiege(calamities = {Calamity.WINTER_IS_COMING, Calamity.DRAGON_ATTACK})
public class WinterDragonGuild {

    public String work(String value) {
        return "dragon-winter:" + value;
    }
}
