package dev.realmframework.fixtures.m1qualifier.multi;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;

@Guild
@Qualifier("dup")
public class FirstStandardGuild implements Standard {

    @Override
    public String standard() {
        return "first";
    }
}
