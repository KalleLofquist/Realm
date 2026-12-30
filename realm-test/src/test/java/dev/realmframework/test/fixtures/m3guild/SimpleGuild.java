package dev.realmframework.test.fixtures.m3guild;

import dev.realmframework.core.Guild;

@Guild
public class SimpleGuild {

    public SimpleGuild() {
    }

    public String greet() {
        return "hello from SimpleGuild";
    }
}
