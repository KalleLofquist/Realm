package dev.realmframework.fixtures.m1lifecycle.override;

import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** Plain superclass whose hooks are overridden and re-annotated by the subclass Guild. */
public abstract class BaseOverriddenGuild {

    @OnCoronation
    protected void crowned() {
        LifecycleOverrideKingdom.EVENTS.add("base-coronation");
    }

    @OnAbdication
    protected void abdicate() {
        LifecycleOverrideKingdom.EVENTS.add("base-abdication");
    }
}
