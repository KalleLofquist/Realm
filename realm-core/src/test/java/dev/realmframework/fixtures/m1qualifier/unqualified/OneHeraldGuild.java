package dev.realmframework.fixtures.m1qualifier.unqualified;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("one")
public class OneHeraldGuild implements Herald {

    @Override
    public String herald() {
        return "one";
    }
}
