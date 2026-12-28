package dev.realmframework.fixtures.m1qualifier.blankparamambiguous;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("two")
public class SecondStampGuild implements Stamp {

    @Override
    public String stamp() {
        return "two";
    }
}
