package dev.realmframework.fixtures.privatehelper.besieged;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Guild with a {@code private} method annotated {@link UnderSiege}. Private methods cannot be
 * intercepted, so this Guild must be left unwrapped with a REALM-CAL-001 diagnostic.
 */
@Guild
public class PrivateBesiegedMethodGuild {

    public PrivateBesiegedMethodGuild() {
    }

    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    private String hidden() {
        return "hidden";
    }

    public String open() {
        return "open";
    }
}
