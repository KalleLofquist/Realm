package dev.realmframework.fixtures.privatehelper.helper;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Besieged Guild with an unannotated {@code private} helper method. The private helper is only
 * reachable from the public entry point and therefore runs on the real target instance.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class PrivateHelperGuild {

    private final int blessing;

    public PrivateHelperGuild() {
        this.blessing = 7;
    }

    private int helper() {
        return blessing;
    }

    public int guarded() {
        return helper();
    }
}
