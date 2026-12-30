package dev.realmframework.fixtures.m3guild;

import dev.realmframework.core.Guild;
import dev.realmframework.guilds.TownCrier;

@Guild
public class CrierConsumerGuild {

    private final TownCrier townCrier;

    public CrierConsumerGuild(TownCrier townCrier) {
        this.townCrier = townCrier;
    }

    public TownCrier townCrier() {
        return townCrier;
    }
}
