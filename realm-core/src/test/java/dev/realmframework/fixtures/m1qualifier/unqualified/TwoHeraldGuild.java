package dev.realmframework.fixtures.m1qualifier.unqualified;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("two")
public class TwoHeraldGuild implements Herald {

    @Override
    public String herald() {
        return "two";
    }
}
