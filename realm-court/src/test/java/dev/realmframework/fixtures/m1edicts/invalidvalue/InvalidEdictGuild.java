package dev.realmframework.fixtures.m1edicts.invalidvalue;

import dev.realmframework.core.Guild;
import dev.realmframework.core.config.Edicts;

@Guild
public class InvalidEdictGuild {

    private final Edicts edicts;

    public InvalidEdictGuild(Edicts edicts) {
        edicts.getInt("edicts.provider");
        this.edicts = edicts;
    }

    public Edicts edicts() {
        return edicts;
    }
}
