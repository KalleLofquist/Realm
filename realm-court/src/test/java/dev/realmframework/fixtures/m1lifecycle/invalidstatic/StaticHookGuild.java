package dev.realmframework.fixtures.m1lifecycle.invalidstatic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

@Guild
public class StaticHookGuild {

    @OnCoronation
    static void crowned() {
    }
}
