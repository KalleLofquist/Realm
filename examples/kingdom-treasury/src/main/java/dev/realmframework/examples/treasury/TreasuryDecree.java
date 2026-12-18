package dev.realmframework.examples.treasury;

import dev.realmframework.core.Guild;
import dev.realmframework.core.HttpMethod;
import dev.realmframework.core.RoyalDecree;

import java.util.Objects;

/**
 * A Guild that proclaims the Royal Decrees (HTTP routes).
 */
@Guild
public class TreasuryDecree {

    private final TreasuryGuild treasury;

    public TreasuryDecree(TreasuryGuild treasury) {
        this.treasury = Objects.requireNonNull(treasury, "treasury");
    }

    @RoyalDecree(path = "/treasury/{id}", method = HttpMethod.GET)
    public Gold getTreasury(String id) {
        return treasury.lookup(id);
    }

    @RoyalDecree(path = "/treasury/transfer", method = HttpMethod.POST)
    public Gold transfer(Gold gold) {
        return treasury.transfer(gold);
    }
}
