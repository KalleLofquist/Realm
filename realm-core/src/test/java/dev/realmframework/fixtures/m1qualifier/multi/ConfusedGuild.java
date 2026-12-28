package dev.realmframework.fixtures.m1qualifier.multi;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
public class ConfusedGuild {

    public ConfusedGuild(@Qualifier("dup") Standard standard) {
    }
}
