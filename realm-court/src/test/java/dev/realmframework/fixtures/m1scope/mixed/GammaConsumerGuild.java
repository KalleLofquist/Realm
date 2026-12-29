package dev.realmframework.fixtures.m1scope.mixed;

import dev.realmframework.core.Guild;

@Guild
public class GammaConsumerGuild {

    private final BetaPrototypeGuild prototype;

    public GammaConsumerGuild(BetaPrototypeGuild prototype) {
        this.prototype = prototype;
    }

    public BetaPrototypeGuild prototype() {
        return prototype;
    }
}
