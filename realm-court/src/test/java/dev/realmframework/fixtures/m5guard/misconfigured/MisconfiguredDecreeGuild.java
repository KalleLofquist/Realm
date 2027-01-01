package dev.realmframework.fixtures.m5guard.misconfigured;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class MisconfiguredDecreeGuild {

    @RoyalDecree(path = "/misconfigured/gate")
    public Map<String, Object> gate() {
        return Map.of("status", "open");
    }
}
