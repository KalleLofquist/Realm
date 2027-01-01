package dev.realmframework.fixtures.m5metrics.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class MetricsDecreeGuild {

    @RoyalDecree(path = "/items/{id}")
    public Map<String, Object> item(String id) {
        return Map.of("id", id);
    }

    @RoyalDecree(path = "/items", method = HttpMethod.POST)
    public Map<String, Object> create(MetricsPayload payload) {
        return Map.of("name", payload.name());
    }
}
