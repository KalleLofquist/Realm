package dev.realmframework.fixtures.m1qualifier.trimming;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
public class TrimmingConsumerGuild {

    private final TrimmingMint gold;
    private final TrimmingMint byBeanName;

    public TrimmingConsumerGuild(@Qualifier(" gold ") TrimmingMint gold,
                                 @Qualifier("blankClassQualifierMintGuild") TrimmingMint byBeanName) {
        this.gold = gold;
        this.byBeanName = byBeanName;
    }

    public TrimmingMint gold() {
        return gold;
    }

    public TrimmingMint byBeanName() {
        return byBeanName;
    }
}
