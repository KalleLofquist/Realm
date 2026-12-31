package dev.realmframework.fixtures.m4bandit.override;

import dev.realmframework.core.Guild;

@Guild
public class BanditOverrideDependencyGuild {

    public String work(String value) {
        return "dep:" + value;
    }
}
