package dev.realmframework.fixtures.m5validation.badbody;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;

@Guild
public class BadBodyGuild {

    @RoyalDecree(path = "/bad-body", method = HttpMethod.POST)
    public Map<String, Object> bad(BadBodyPayload payload) {
        return Map.of("count", payload.count());
    }
}
