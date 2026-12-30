package dev.realmframework.fixtures.m3guild;

import dev.realmframework.core.Guild;
import dev.realmframework.guilds.InMemoryArchive;

@Guild
public class GoldArchive extends InMemoryArchive<Gold, String> {

    public GoldArchive() {
    }

    @Override
    protected String idOf(Gold gold) {
        return gold.id();
    }
}
