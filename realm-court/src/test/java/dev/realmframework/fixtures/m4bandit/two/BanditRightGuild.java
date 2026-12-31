package dev.realmframework.fixtures.m4bandit.two;

import dev.realmframework.core.Guild;

@Guild
public class BanditRightGuild {

    public String work(String value) {
        return "right:" + value;
    }
}
