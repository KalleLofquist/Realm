package dev.realmframework.fixtures.m1qualifier.trimming;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/** Class qualifier has surrounding whitespace and must trim to {@code gold} without renaming. */
@Guild
@Qualifier("  gold  ")
public class TrimmedGoldMintGuild implements TrimmingMint {

    @Override
    public String mint() {
        return "gold";
    }
}
