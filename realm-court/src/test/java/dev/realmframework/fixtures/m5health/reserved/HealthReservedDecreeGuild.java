package dev.realmframework.fixtures.m5health.reserved;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

/**
 * Declares user routes at the reserved framework paths to verify fall-through behaviour when the
 * built-in endpoints are disabled and built-in precedence when they are enabled.
 */
@Guild
public class HealthReservedDecreeGuild {

    @RoyalDecree(path = "/realm/health")
    public Map<String, Object> health() {
        return Map.of("source", "decree");
    }

    @RoyalDecree(path = "/realm/metrics")
    public Map<String, Object> metrics() {
        return Map.of("source", "decree");
    }
}
