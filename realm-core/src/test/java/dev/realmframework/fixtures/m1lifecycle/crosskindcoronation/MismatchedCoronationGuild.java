package dev.realmframework.fixtures.m1lifecycle.crosskindcoronation;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

/** Overrides an {@code @OnCoronation} superclass hook with {@code @OnAbdication}: REALM-DI-007. */
@Guild
public class MismatchedCoronationGuild extends BaseCoronationGuild {

    @Override
    @OnAbdication
    protected void rite() {
    }
}
