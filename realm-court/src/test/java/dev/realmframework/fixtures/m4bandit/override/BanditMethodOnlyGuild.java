package dev.realmframework.fixtures.m4bandit.override;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
public class BanditMethodOnlyGuild {

    private final BanditOverrideDependencyGuild dependency;

    public BanditMethodOnlyGuild(BanditOverrideDependencyGuild dependency) {
        this.dependency = dependency;
    }

    @UnderSiege(calamities = Calamity.BANDIT_RAID)
    public String fetch(String value) {
        return "method->" + dependency.work(value);
    }

    public String open(String value) {
        return "open->" + dependency.work(value);
    }
}
