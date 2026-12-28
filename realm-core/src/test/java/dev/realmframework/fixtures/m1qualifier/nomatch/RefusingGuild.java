package dev.realmframework.fixtures.m1qualifier.nomatch;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
public class RefusingGuild {

    public RefusingGuild(@Qualifier("bronze") Relic relic) {
    }
}
