package dev.realmframework.fixtures.ambiguous;

import dev.realmframework.core.Guild;

@Guild
public class SecondContractGuild implements Contract {

    @Override
    public String name() {
        return "second";
    }
}
