package dev.realmframework.fixtures.wiring;

import dev.realmframework.core.Guild;

@Guild
public class BetaGuild {

    private final GammaGuild gamma;

    public BetaGuild(GammaGuild gamma) {
        this.gamma = gamma;
    }

    public String describe() {
        return "beta(" + gamma.value() + ")";
    }
}
