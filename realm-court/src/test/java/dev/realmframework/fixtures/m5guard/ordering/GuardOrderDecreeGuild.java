package dev.realmframework.fixtures.m5guard.ordering;

import dev.realmframework.core.Guild;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.guard.NotBlank;
import dev.realmframework.guard.Size;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Guild
public class GuardOrderDecreeGuild {

    private final AtomicInteger invocations = new AtomicInteger();

    public int invocations() {
        return invocations.get();
    }

    @RoyalDecree(path = "/guarded/item/{id}")
    public Map<String, Object> item(@NotBlank @Size(max = 8) String id) {
        invocations.incrementAndGet();
        GuardTrace.add("route:" + id);
        return Map.of("id", id);
    }
}
