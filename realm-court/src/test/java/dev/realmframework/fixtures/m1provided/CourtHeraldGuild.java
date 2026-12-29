package dev.realmframework.fixtures.m1provided;

import dev.realmframework.core.Guild;

@Guild
public class CourtHeraldGuild implements Herald {

    private String name = "guild";

    public CourtHeraldGuild() {
    }

    @Override
    public String name() {
        return name;
    }

    public void rename(String name) {
        this.name = name;
    }
}
