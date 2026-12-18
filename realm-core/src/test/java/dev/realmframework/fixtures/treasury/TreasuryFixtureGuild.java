package dev.realmframework.fixtures.treasury;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@Guild
@UnderSiege(calamities = Calamity.DRAGON_ATTACK)
public class TreasuryFixtureGuild {

    private final Map<String, TreasuryGold> vault = new ConcurrentHashMap<>();

    public TreasuryFixtureGuild() {
        vault.put("king", new TreasuryGold("king", 1000));
    }

    public TreasuryGold transfer(TreasuryGold gold) {
        Objects.requireNonNull(gold, "gold");
        Objects.requireNonNull(gold.holder(), "gold.holder");
        return vault.merge(gold.holder(), gold,
                (existing, incoming) -> new TreasuryGold(existing.holder(), existing.amount() + incoming.amount()));
    }

    public TreasuryGold lookup(String id) {
        return vault.getOrDefault(id, new TreasuryGold(id, 0));
    }
}
