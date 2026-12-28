package dev.realmframework.fixtures.m1lifecycle.override;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** Both base and subclass annotate the overridden hooks; each must run exactly once. */
@Guild
public class OverriddenRiteGuild extends BaseOverriddenGuild {

    @Override
    @OnCoronation
    protected void crowned() {
        LifecycleOverrideKingdom.EVENTS.add("sub-coronation");
        LifecycleOverrideKingdom.coronationInstance = this;
    }

    @Override
    @OnAbdication
    protected void abdicate() {
        LifecycleOverrideKingdom.EVENTS.add("sub-abdication");
        LifecycleOverrideKingdom.abdicationInstance = this;
    }
}
