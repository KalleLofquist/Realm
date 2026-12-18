package dev.realmframework.fixtures.edge;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

/**
 * Guild whose sole purpose is to exercise HTTP edge cases: null returns, thrown exceptions,
 * path conversion failures, empty and oversized bodies, void handlers and multi-method routes.
 * Not under siege, so calamities never interfere.
 */
@Guild
public class EdgeGuild {

    public EdgeGuild() {
    }

    @RoyalDecree(path = "/edge/echo/{id}", method = HttpMethod.GET)
    public Map<String, Object> echo(String id) {
        return Map.of("id", id);
    }

    @RoyalDecree(path = "/edge/number/{n}", method = HttpMethod.GET)
    public Map<String, Object> number(int n) {
        return Map.of("doubled", n * 2);
    }

    @RoyalDecree(path = "/edge/payload", method = HttpMethod.POST)
    public EdgePayload create(EdgePayload payload) {
        return payload;
    }

    @RoyalDecree(path = "/edge/null", method = HttpMethod.GET)
    public EdgePayload nothing() {
        return null;
    }

    @RoyalDecree(path = "/edge/boom", method = HttpMethod.GET)
    public Map<String, Object> boom() {
        throw new IllegalStateException("kaboom-secret-marker");
    }

    @RoyalDecree(path = "/edge/void", method = HttpMethod.POST)
    public void touch() {
        // Intentionally empty: proves a void handler maps to 204 with no body.
    }

    @RoyalDecree(path = "/edge/multi", method = HttpMethod.GET)
    public Map<String, Object> multiGet() {
        return Map.of("method", "GET");
    }

    @RoyalDecree(path = "/edge/multi", method = HttpMethod.POST)
    public Map<String, Object> multiPost(EdgePayload payload) {
        return Map.of("method", "POST", "name", payload.name());
    }
}
