package dev.realmframework.fixtures.m1prototyperoute.inheriteddecree;

import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

/** Plain superclass contributing a public {@code @RoyalDecree} method to its Guild subclass. */
public class DecreeBase {

    @RoyalDecree(path = "/inherited", method = HttpMethod.GET)
    public Map<String, String> inheritedDecree() {
        return Map.of("status", "inherited");
    }
}
