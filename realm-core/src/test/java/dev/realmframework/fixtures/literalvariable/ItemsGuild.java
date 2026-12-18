package dev.realmframework.fixtures.literalvariable;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

/**
 * Guild with two GET routes sharing a prefix: a variable route and a literal route.
 * Registration order: variable first (alphabetically by field name), literal second.
 * The literal must win when the literal path is requested.
 */
@Guild
public class ItemsGuild {

    @RoyalDecree(path = "/items/{id}", method = HttpMethod.GET)
    public Map<String, String> getById(String id) {
        return Map.of("route", "variable", "id", id);
    }

    @RoyalDecree(path = "/items/total", method = HttpMethod.GET)
    public Map<String, String> getTotal() {
        return Map.of("route", "literal");
    }
}
