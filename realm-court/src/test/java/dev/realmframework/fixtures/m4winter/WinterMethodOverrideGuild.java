package dev.realmframework.fixtures.m4winter;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Guild with class-level {WINTER_IS_COMING, DRAGON_ATTACK} but a method override with only
 * {DRAGON_ATTACK} — so winter does NOT apply to that method, and dragon uses base probability.
 */
@Guild
@UnderSiege(calamities = {Calamity.WINTER_IS_COMING, Calamity.DRAGON_ATTACK})
public class WinterMethodOverrideGuild {

    /** Override removes WINTER_IS_COMING; dragon uses base probability (not winter-scaled). */
    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    public String dragonOnly(String value) {
        return "dragon-only:" + value;
    }

    /** No override; both WINTER_IS_COMING and DRAGON_ATTACK from class-level. */
    public String bothCalamities(String value) {
        return "both:" + value;
    }
}
