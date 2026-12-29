package dev.realmframework.fixtures.m1edicts.missingrequired;

import dev.realmframework.core.Guild;
import dev.realmframework.core.config.Edicts;

@Guild
public class MissingEdictGuild {

    private final Edicts edicts;

    public MissingEdictGuild(Edicts edicts) {
        edicts.getInt("no.such.key");
        this.edicts = edicts;
    }

    public Edicts edicts() {
        return edicts;
    }
}
