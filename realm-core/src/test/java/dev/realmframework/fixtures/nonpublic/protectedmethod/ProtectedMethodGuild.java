package dev.realmframework.fixtures.nonpublic.protectedmethod;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Besieged Guild with a {@code protected} instance method. Such a method is not part of the M0
 * interception contract and must be rejected with REALM-CAL-001.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class ProtectedMethodGuild {

    public ProtectedMethodGuild() {
    }

    protected String guarded() {
        return "guarded";
    }

    public String open() {
        return "open";
    }
}
