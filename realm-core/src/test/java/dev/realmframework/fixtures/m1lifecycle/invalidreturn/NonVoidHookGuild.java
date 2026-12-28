package dev.realmframework.fixtures.m1lifecycle.invalidreturn;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

@Guild
public class NonVoidHookGuild {

    @OnCoronation
    String crowned() {
        return "crown";
    }
}
