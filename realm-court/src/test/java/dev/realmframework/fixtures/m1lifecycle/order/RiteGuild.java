package dev.realmframework.fixtures.m1lifecycle.order;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.OnCoronation;

@Guild
public class RiteGuild extends BaseRiteGuild {

    private final TallyGuild tally;

    public RiteGuild(TallyGuild tally) {
        this.tally = tally;
    }

    @OnCoronation
    void guildCoronation() {
        LifecycleOrderKingdom.EVENTS.add("guild-coronation(" + tally.mark() + ")");
    }

    @OnAbdication
    void guildAbdication() {
        LifecycleOrderKingdom.EVENTS.add("guild-abdication");
    }
}
