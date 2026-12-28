package dev.realmframework.fixtures.m1prototyperoute.decree;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.core.Scope;

import java.util.Map;

/** A prototype Guild may not proclaim a Royal Decree; boot must fail with REALM-HTTP-005. */
@Guild(scope = Scope.PROTOTYPE)
public class EphemeralDecreeGuild {

    private static int created;

    public EphemeralDecreeGuild() {
        created++;
    }

    @RoyalDecree(path = "/ephemeral", method = HttpMethod.GET)
    public Map<String, String> decree() {
        return Map.of("status", "ephemeral");
    }

    public static int createdCount() {
        return created;
    }

    public static void reset() {
        created = 0;
    }
}
