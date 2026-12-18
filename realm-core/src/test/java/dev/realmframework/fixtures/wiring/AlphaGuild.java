package dev.realmframework.fixtures.wiring;

import dev.realmframework.core.Guild;

@Guild
public class AlphaGuild {

    private final BetaGuild beta;

    public AlphaGuild(BetaGuild beta) {
        this.beta = beta;
    }

    public String describe() {
        return "alpha(" + beta.describe() + ")";
    }
}
