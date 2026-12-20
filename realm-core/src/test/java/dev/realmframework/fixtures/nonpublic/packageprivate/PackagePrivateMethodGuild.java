package dev.realmframework.fixtures.nonpublic.packageprivate;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Besieged Guild with a package-private instance method. Such a method is not part of the M0
 * interception contract and must be rejected with REALM-CAL-001.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class PackagePrivateMethodGuild {

    public PackagePrivateMethodGuild() {
    }

    String hidden() {
        return "hidden";
    }

    public String open() {
        return "open";
    }
}
