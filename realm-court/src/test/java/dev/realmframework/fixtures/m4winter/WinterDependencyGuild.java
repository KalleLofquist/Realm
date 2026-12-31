package dev.realmframework.fixtures.m4winter;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/** A dependency Guild covered only by DRAGON_ATTACK (no winter). */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class WinterDependencyGuild {

    public String work(String value) {
        return "dep:" + value;
    }
}
