package dev.realmframework.fixtures.m5validation.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.QueryParam;
import dev.realmframework.core.RoyalDecree;
import dev.realmframework.guard.Max;
import dev.realmframework.guard.Min;
import dev.realmframework.guard.NotBlank;
import dev.realmframework.guard.Required;
import dev.realmframework.guard.Size;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

@Guild
public class ValidationGuild {

    private final AtomicInteger invocations = new AtomicInteger();

    public int invocations() {
        return invocations.get();
    }

    @RoyalDecree(path = "/validate/item/{id}")
    public Map<String, Object> item(
            @NotBlank @Size(max = 8) String id,
            @QueryParam("amount") @Min(1) @Max(100) int amount) {
        invocations.incrementAndGet();
        return Map.of("id", id, "amount", amount);
    }

    @RoyalDecree(path = "/validate/search")
    public Map<String, Object> search(@QueryParam("term") @NotBlank String term) {
        invocations.incrementAndGet();
        return Map.of("term", term);
    }

    @RoyalDecree(path = "/validate/order", method = HttpMethod.POST)
    public Map<String, Object> order(@Required ValidationOrder order) {
        invocations.incrementAndGet();
        return Map.of("holder", order.holder(), "amount", order.amount());
    }

    @RoyalDecree(path = "/validate/inventory", method = HttpMethod.POST)
    public Map<String, Object> inventory(ValidationInventory inventory) {
        invocations.incrementAndGet();
        return Map.of("count", inventory.items().size());
    }
}
