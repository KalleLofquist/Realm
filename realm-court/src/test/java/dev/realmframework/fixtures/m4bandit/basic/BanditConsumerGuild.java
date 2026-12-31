package dev.realmframework.fixtures.m4bandit.basic;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditConsumerGuild {

    private final BanditDependencyGuild dependency;

    public BanditConsumerGuild(BanditDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String fetch(String value) {
        return "consumer->" + dependency.work(value);
    }

    public String local(String value) {
        return "local:" + value;
    }

    @RoyalDecree(path = "/bandit", method = HttpMethod.GET)
    public Map<String, String> route() {
        return Map.of("value", dependency.work("http"));
    }
}
