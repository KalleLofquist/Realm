package dev.realmframework.fixtures.m1scope.cycle;

import dev.realmframework.core.Guild;

/** Singleton half of a prototype -> singleton -> prototype dependency cycle. */
@Guild
public class CycleSingletonGuild {

    public CycleSingletonGuild(CyclePrototypeGuild prototype) {
    }
}
