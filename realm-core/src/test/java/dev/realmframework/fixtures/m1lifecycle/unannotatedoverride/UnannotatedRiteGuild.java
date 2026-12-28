package dev.realmframework.fixtures.m1lifecycle.unannotatedoverride;

import dev.realmframework.core.Guild;

/**
 * Overrides the annotated superclass hooks without annotations; the superclass hook declaration
 * still dispatches virtually to these methods exactly once.
 */
@Guild
public class UnannotatedRiteGuild extends BaseUnannotatedGuild {

    @Override
    protected void crowned() {
        UnannotatedOverrideKingdom.EVENTS.add("sub-coronation");
        UnannotatedOverrideKingdom.coronationInstance = this;
    }

    @Override
    protected void abdicate() {
        UnannotatedOverrideKingdom.EVENTS.add("sub-abdication");
        UnannotatedOverrideKingdom.abdicationInstance = this;
    }
}
