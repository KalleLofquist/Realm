package dev.realmframework.fixtures.m4bandit.basic;

import dev.realmframework.core.Guild;

@Guild
public class BanditDependencyGuild {

    public String work(String value) {
        return "dep:" + value;
    }

    public String ping() {
        return "pong";
    }
}
