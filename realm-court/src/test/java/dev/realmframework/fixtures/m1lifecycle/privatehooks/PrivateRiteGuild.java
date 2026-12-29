package dev.realmframework.fixtures.m1lifecycle.privatehooks;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/**
 * Declares private hooks with the same signatures as the superclass's private hooks; the two are
 * distinct, so both the base and subclass hooks must run once.
 */
@Guild
public class PrivateRiteGuild extends PrivateBaseGuild {

    @OnCoronation
    private void crowned() {
        PrivateHooksKingdom.EVENTS.add("sub-coronation");
    }

    @OnAbdication
    private void abdicate() {
        PrivateHooksKingdom.EVENTS.add("sub-abdication");
    }
}
