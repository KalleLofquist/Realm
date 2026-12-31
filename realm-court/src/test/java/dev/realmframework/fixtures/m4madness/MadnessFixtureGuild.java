package dev.realmframework.fixtures.m4madness;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Guild under King's Madness (and all other calamities) for integration testing.
 * Has no Guild dependencies so BANDIT_RAID selection will have no edges to cut.
 */
@Guild
public class MadnessFixtureGuild {

    @UnderSiege(calamities = {
            Calamity.KINGS_MADNESS,
            Calamity.DRAGON_ATTACK,
            Calamity.PLAGUE,
            Calamity.PEASANT_REBELLION,
            Calamity.FAMINE,
            Calamity.BANDIT_RAID,
            Calamity.WINTER_IS_COMING
    })
    public String invoke(String value) {
        return "done:" + value;
    }
}
