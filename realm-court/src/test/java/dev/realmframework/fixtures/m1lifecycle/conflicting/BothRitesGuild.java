package dev.realmframework.fixtures.m1lifecycle.conflicting;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

/** One method carrying both annotations must fail boot with REALM-DI-007. */
@Guild
public class BothRitesGuild {

    @OnCoronation
    @OnAbdication
    void both() {
    }
}
