package dev.realmframework.fixtures.m1qualifier.blankparam;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/** Blank parameter qualifier means unqualified resolution, so the single candidate is selected. */
@Guild
public class BlankParamConsumerGuild {

    private final Seal seal;

    public BlankParamConsumerGuild(@Qualifier("   ") Seal seal) {
        this.seal = seal;
    }

    public Seal seal() {
        return seal;
    }
}
