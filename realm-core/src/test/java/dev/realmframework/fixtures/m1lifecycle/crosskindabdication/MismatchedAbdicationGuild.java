package dev.realmframework.fixtures.m1lifecycle.crosskindabdication;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

/** Overrides an {@code @OnAbdication} superclass hook with {@code @OnCoronation}: REALM-DI-007. */
@Guild
public class MismatchedAbdicationGuild extends BaseAbdicationGuild {

    @Override
    @OnCoronation
    protected void rite() {
    }
}
