package dev.realmframework.fixtures.m4bandit.prototype;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.core.UnderSiege;

@Guild(scope = Scope.PROTOTYPE)
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditPrototypeConsumerGuild {

    private final BanditPrototypeDependencyGuild dependency;

    public BanditPrototypeConsumerGuild(BanditPrototypeDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String fetch(String value) {
        return "proto-consumer->" + dependency.work(value);
    }
}
