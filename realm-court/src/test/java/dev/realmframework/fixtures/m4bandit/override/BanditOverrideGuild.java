package dev.realmframework.fixtures.m4bandit.override;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = Calamity.BANDIT_RAID)
public class BanditOverrideGuild {

    private final BanditOverrideDependencyGuild dependency;

    public BanditOverrideGuild(BanditOverrideDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String covered(String value) {
        return "covered->" + dependency.work(value);
    }

    @UnderSiege(calamities = Calamity.PLAGUE)
    public String plagueOnly(String value) {
        return "plague->" + dependency.work(value);
    }
}
