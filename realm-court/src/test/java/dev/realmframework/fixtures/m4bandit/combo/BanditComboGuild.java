package dev.realmframework.fixtures.m4bandit.combo;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

@Guild
@UnderSiege(calamities = {Calamity.DRAGON_ATTACK, Calamity.BANDIT_RAID})
public class BanditComboGuild {

    private final BanditComboDependencyGuild dependency;

    public BanditComboGuild(BanditComboDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String work(String value) {
        return "combo->" + dependency.work(value);
    }
}
