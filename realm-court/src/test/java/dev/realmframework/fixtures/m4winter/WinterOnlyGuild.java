package dev.realmframework.fixtures.m4winter;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/** Guild covered only by WINTER_IS_COMING. */
@Guild
@UnderSiege(calamities = Calamity.WINTER_IS_COMING)
public class WinterOnlyGuild {

    public String work(String value) {
        return "winter:" + value;
    }
}
