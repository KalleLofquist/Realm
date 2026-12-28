package dev.realmframework.fixtures.m1qualifier.unqualified;

import dev.realmframework.core.Guild;

/** Unqualified parameter: with two candidates this must stay ambiguous. */
@Guild
public class NeedsHeraldGuild {

    public NeedsHeraldGuild(Herald herald) {
    }
}
