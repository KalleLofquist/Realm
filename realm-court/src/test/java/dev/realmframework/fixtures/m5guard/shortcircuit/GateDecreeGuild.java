package dev.realmframework.fixtures.m5guard.shortcircuit;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.guard.NotBlank;
import dev.realmframework.guard.Size;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Guild
public class GateDecreeGuild {

    private final AtomicInteger invocations = new AtomicInteger();

    public int invocations() {
        return invocations.get();
    }

    @RoyalDecree(path = "/gate/item/{id}")
    public Map<String, Object> item(@NotBlank @Size(max = 8) String id) {
        invocations.incrementAndGet();
        return Map.of("id", id);
    }
}
