package dev.realmframework.fixtures.m4bandit.two;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditTwoConsumerGuild {

    private final BanditLeftGuild left;
    private final BanditRightGuild right;

    public BanditTwoConsumerGuild(BanditLeftGuild left, BanditRightGuild right) {
        this.left = left;
        this.right = right;
    }

    public String callLeft(String value) {
        return "consumer->" + left.work(value);
    }

    public String callRight(String value) {
        return "consumer->" + right.work(value);
    }

    public String callNone(String value) {
        return "none:" + value;
    }
}
