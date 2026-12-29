package dev.realmframework.fixtures.m1lifecycle.coronationfail;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

/**
 * Depends on {@link AlphaStewardGuild} and fails during coronation. The dependency singleton must
 * be abdicated when boot fails, even though this Guild's own coronation never completed.
 */
@Guild
public class ZetaFailingGuild {

    private final AlphaStewardGuild steward;

    public ZetaFailingGuild(AlphaStewardGuild steward) {
        this.steward = steward;
    }

    @OnCoronation
    void crowned() {
        throw new IllegalStateException("coronation-boom");
    }
}
