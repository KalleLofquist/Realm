package dev.realmframework.fixtures.m4bandit.nested;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditNestedBGuild {

    private final BanditNestedCGuild c;

    public BanditNestedBGuild(BanditNestedCGuild c) {
        this.c = c;
    }

    public String run(String value) {
        return "B->" + c.work(value);
    }
}
