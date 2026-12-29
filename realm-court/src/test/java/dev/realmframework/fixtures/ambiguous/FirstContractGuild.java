package dev.realmframework.fixtures.ambiguous;

import dev.realmframework.core.Guild;

@Guild
public class FirstContractGuild implements Contract {

    @Override
    public String name() {
        return "first";
    }
}
