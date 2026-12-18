package dev.realmframework.examples.treasury;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A plain concrete Guild — no interface. The realm must be able to intercept it anyway.
 */
@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class TreasuryGuild {

    private final Map<String, Gold> vault = new ConcurrentHashMap<>();

    public TreasuryGuild() {
        vault.put("king", new Gold("king", 1000));
    }

    public Gold transfer(Gold gold) {
        Objects.requireNonNull(gold, "gold");
        Objects.requireNonNull(gold.holder(), "gold.holder");
        return vault.merge(gold.holder(), gold,
                (existing, incoming) -> new Gold(existing.holder(), existing.amount() + incoming.amount()));
    }

    public Gold lookup(String id) {
        return vault.getOrDefault(id, new Gold(id, 0));
    }
}
