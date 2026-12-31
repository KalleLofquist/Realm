package dev.realmframework.fixtures.m4bandit.two;

import dev.realmframework.core.Guild;

@Guild
public class BanditOtherConsumerGuild {

    private final BanditLeftGuild left;

    public BanditOtherConsumerGuild(BanditLeftGuild left) {
        this.left = left;
    }

    public String useLeft(String value) {
        return "other->" + left.work(value);
    }
}
