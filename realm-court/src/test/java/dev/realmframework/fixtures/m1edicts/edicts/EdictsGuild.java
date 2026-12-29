package dev.realmframework.fixtures.m1edicts.edicts;

import dev.realmframework.core.Guild;
import dev.realmframework.core.config.Edicts;

import java.util.List;

@Guild
public class EdictsGuild {

    private final Edicts edicts;

    public EdictsGuild(Edicts edicts) {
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

    public long levies() {
        return edicts.getLong("edicts.levies");
    }

    public double tribute() {
        return edicts.getDouble("edicts.tribute");
    }

    public boolean open() {
        return edicts.getBoolean("edicts.open");
    }

    public List<String> coins() {
        return edicts.getList("edicts.coins");
    }

    public List<String> emptyList() {
        return edicts.getList("edicts.emptyList");
    }

    public String nestedDeepKey() {
        return edicts.get("edicts.nested.deep.key");
    }

    public boolean has(String key) {
        return edicts.has(key);
    }

    public List<String> profiles() {
        return edicts.profiles();
    }
}
