package dev.realmframework.fixtures.m4bandit.contract;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditContractConsumerGuild {

    private final BanditContract dependency;

    public BanditContractConsumerGuild(BanditContract dependency) {
        this.dependency = dependency;
    }

    public String fetch(String value) {
        return "contract-consumer->" + dependency.work(value);
    }
}
