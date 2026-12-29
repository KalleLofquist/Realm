package dev.realmframework.fixtures.m1lifecycle.crosskindcoronation;

import dev.realmframework.core.OnCoronation;

/** Superclass declares an {@code @OnCoronation} hook that the subclass overrides as abdication. */
public abstract class BaseCoronationGuild {

    @OnCoronation
    protected void rite() {
    }
}
