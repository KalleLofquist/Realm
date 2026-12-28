package dev.realmframework.fixtures.m1scope.mixed;

import dev.realmframework.core.Guild;

@Guild
public class AlphaConsumerGuild {

    private final BetaPrototypeGuild prototype;

    public AlphaConsumerGuild(BetaPrototypeGuild prototype) {
        this.prototype = prototype;
    }

    public BetaPrototypeGuild prototype() {
        return prototype;
    }
}
