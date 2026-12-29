package dev.realmframework.fixtures.m1edicts.prototype;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.core.config.Edicts;

@Guild(scope = Scope.PROTOTYPE)
public class PrototypeEdictsGuild {

    private final Edicts edicts;

    public PrototypeEdictsGuild(Edicts edicts) {
        this.edicts = edicts;
    }

    public Edicts edicts() {
        return edicts;
    }

    public String provider() {
        return edicts.get("edicts.provider");
    }

    public int guards() {
        return edicts.getInt("edicts.guards");
    }
}
