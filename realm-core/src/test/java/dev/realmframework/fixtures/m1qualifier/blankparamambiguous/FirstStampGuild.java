package dev.realmframework.fixtures.m1qualifier.blankparamambiguous;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("one")
public class FirstStampGuild implements Stamp {

    @Override
    public String stamp() {
        return "one";
    }
}
