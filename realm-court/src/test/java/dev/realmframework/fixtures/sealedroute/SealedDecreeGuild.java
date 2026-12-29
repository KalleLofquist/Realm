package dev.realmframework.fixtures.sealedroute;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.UnderSiege;

import java.util.Map;

/**
 * A final, besieged Guild that still proclaims a Royal Decree. Startup must emit REALM-CAL-001
 * and leave the bean unwrapped, yet the route must still be served.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public final class SealedDecreeGuild {

    public SealedDecreeGuild() {
    }

    @RoyalDecree(path = "/sealed/decree", method = HttpMethod.GET)
    public Map<String, String> decree() {
        return Map.of("status", "sealed-but-serving");
    }
}
