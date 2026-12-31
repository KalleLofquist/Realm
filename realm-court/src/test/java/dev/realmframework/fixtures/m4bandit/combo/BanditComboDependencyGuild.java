package dev.realmframework.fixtures.m4bandit.combo;

import dev.realmframework.core.Guild;

@Guild
public class BanditComboDependencyGuild {

    public String work(String value) {
        return "dep:" + value;
    }
}
