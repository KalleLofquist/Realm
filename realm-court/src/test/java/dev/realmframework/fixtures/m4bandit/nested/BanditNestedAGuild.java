package dev.realmframework.fixtures.m4bandit.nested;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditNestedAGuild {

    private final BanditNestedBGuild b;
    private final BanditNestedDGuild d;

    public BanditNestedAGuild(BanditNestedBGuild b, BanditNestedDGuild d) {
        this.b = b;
        this.d = d;
    }

    public String callB(String value) {
        return "A->" + b.run(value);
    }

    public String callD(String value) {
        return "A->" + d.work(value);
    }

    public String callNone(String value) {
        return "A-none:" + value;
    }
}
