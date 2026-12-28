package dev.realmframework.fixtures.m1qualifier.multi;

import dev.realmframework.core.Guild;

/** Bean name {@code dup} matches the same qualifier value as {@link FirstStandardGuild}. */
@Guild(name = "dup")
public class SecondStandardGuild implements Standard {

    @Override
    public String standard() {
        return "second";
    }
}
