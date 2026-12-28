package dev.realmframework.fixtures.m1qualifier.precedence;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
public class AliasSeekerGuild {

    public AliasSeekerGuild(@Qualifier("alias") Badge badge) {
    }
}
