package dev.realmframework.fixtures.m1qualifier.blankparamambiguous;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

/** Blank parameter qualifier is unqualified; with two candidates this must stay ambiguous. */
@Guild
public class NeedsStampGuild {

    public NeedsStampGuild(@Qualifier("   ") Stamp stamp) {
    }
}
