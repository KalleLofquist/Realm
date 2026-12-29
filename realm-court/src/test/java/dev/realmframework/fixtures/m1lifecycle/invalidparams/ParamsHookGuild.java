package dev.realmframework.fixtures.m1lifecycle.invalidparams;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

@Guild
public class ParamsHookGuild {

    @OnCoronation
    void crowned(String banner) {
    }
}
