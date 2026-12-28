package dev.realmframework.fixtures.m1lifecycle.order;

import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** Plain superclass (not a {@code @Guild}) that contributes lifecycle hooks. */
public abstract class BaseRiteGuild {

    @OnCoronation
    void baseCoronation() {
        LifecycleOrderKingdom.EVENTS.add("base-coronation");
    }

    @OnAbdication
    void baseAbdication() {
        LifecycleOrderKingdom.EVENTS.add("base-abdication");
    }
}
