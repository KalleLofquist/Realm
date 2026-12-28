package dev.realmframework.fixtures.m1lifecycle.privatehooks;

import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** Private superclass hook methods are not overridden by subclass methods of the same signature. */
public abstract class PrivateBaseGuild {

    @OnCoronation
    private void crowned() {
        PrivateHooksKingdom.EVENTS.add("base-coronation");
    }

    @OnAbdication
    private void abdicate() {
        PrivateHooksKingdom.EVENTS.add("base-abdication");
    }
}
