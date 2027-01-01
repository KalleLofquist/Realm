package dev.realmframework.fixtures.m5guard.throwing;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class ThrowingDecreeGuild {

    @RoyalDecree(path = "/throwing/gate")
    public Map<String, Object> gate() {
        return Map.of("status", "open");
    }
}
