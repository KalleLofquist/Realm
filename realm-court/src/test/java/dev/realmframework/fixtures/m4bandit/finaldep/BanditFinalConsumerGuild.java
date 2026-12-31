package dev.realmframework.fixtures.m4bandit.finaldep;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditFinalConsumerGuild {

    private final BanditFinalDependencyGuild dependency;

    public BanditFinalConsumerGuild(BanditFinalDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String fetch(String value) {
        return "consumer->" + dependency.work(value);
    }
}
