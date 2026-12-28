package dev.realmframework.fixtures.m1prototyperoute.privatedecree;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.Scope;

import java.util.Map;

/** Prototype with only a private {@code @RoyalDecree}: the private decree is ignored at boot. */
@Guild(scope = Scope.PROTOTYPE)
public class HiddenDecreeGuild {

    private static int created;

    public HiddenDecreeGuild() {
        created++;
    }

    @RoyalDecree(path = "/hidden", method = HttpMethod.GET)
    private Map<String, String> hiddenDecree() {
        return Map.of("status", "hidden");
    }

    public static int createdCount() {
        return created;
    }

    public static void reset() {
        created = 0;
    }
}
