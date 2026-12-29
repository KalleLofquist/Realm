package dev.realmframework.fixtures.m1scope.cycle;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

/** Prototype half of a prototype -> singleton -> prototype dependency cycle. */
@Guild(scope = Scope.PROTOTYPE)
public class CyclePrototypeGuild {

    public CyclePrototypeGuild(CycleSingletonGuild singleton) {
    }
}
