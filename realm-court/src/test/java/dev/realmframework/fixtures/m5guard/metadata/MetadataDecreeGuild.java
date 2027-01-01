package dev.realmframework.fixtures.m5guard.metadata;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class MetadataDecreeGuild {

    @RoyalDecree(path = "/metadata/items/{id}", method = HttpMethod.POST)
    public Map<String, Object> item(String id, MetadataPayload payload) {
        return Map.of("id", id, "name", payload.name());
    }
}
