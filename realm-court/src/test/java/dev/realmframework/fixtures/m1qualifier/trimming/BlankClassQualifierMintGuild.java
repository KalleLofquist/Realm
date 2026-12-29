package dev.realmframework.fixtures.m1qualifier.trimming;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/** Blank class qualifier is absent; the Guild is selectable by its default bean name. */
@Guild
@Qualifier("   ")
public class BlankClassQualifierMintGuild implements TrimmingMint {

    @Override
    public String mint() {
        return "blank-class";
    }
}
