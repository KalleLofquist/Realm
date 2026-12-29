package dev.realmframework.fixtures.m1qualifier.blankparam;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("only")
public class OnlySealGuild implements Seal {

    @Override
    public String mark() {
        return "only";
    }
}
