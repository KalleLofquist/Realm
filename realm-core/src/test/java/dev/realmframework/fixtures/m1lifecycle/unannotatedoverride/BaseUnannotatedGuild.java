package dev.realmframework.fixtures.m1lifecycle.unannotatedoverride;

import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** Plain superclass whose annotated hooks are overridden without annotations by the subclass. */
public abstract class BaseUnannotatedGuild {

    @OnCoronation
    protected void crowned() {
        UnannotatedOverrideKingdom.EVENTS.add("base-coronation");
    }

    @OnAbdication
    protected void abdicate() {
        UnannotatedOverrideKingdom.EVENTS.add("base-abdication");
    }
}
