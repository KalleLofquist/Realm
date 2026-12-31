package dev.realmframework.fixtures.m4bandit.finaldep;

import dev.realmframework.core.Guild;

@Guild
public final class BanditFinalDependencyGuild {

    public String work(String value) {
        return "final-dep:" + value;
    }
}
