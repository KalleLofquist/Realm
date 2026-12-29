package dev.realmframework.fixtures.treasury;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Map;
import java.util.Objects;

@Guild
public class TreasuryFixtureDecree {

    private final TreasuryFixtureGuild treasury;

    public TreasuryFixtureDecree(TreasuryFixtureGuild treasury) {
        this.treasury = Objects.requireNonNull(treasury, "treasury");
    }

    @RoyalDecree(path = "/treasury/{id}", method = HttpMethod.GET)
    public TreasuryGold getTreasury(String id) {
        return treasury.lookup(id);
    }

    @RoyalDecree(path = "/treasury/transfer", method = HttpMethod.POST)
    public TreasuryGold transfer(TreasuryGold gold) {
        return treasury.transfer(gold);
    }

    @RoyalDecree(path = "/decree/omen", method = HttpMethod.GET)
    public Map<String, String> omen() {
        return Map.of("omen", "clear");
    }
}
