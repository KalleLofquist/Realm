package dev.realmframework.fixtures.m1qualifier.prototypes;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;
import dev.realmframework.core.Scope;

/** Prototype consumer: each lookup must inject fresh prototype Relic instances. */
@Guild(scope = Scope.PROTOTYPE)
public class PrototypeRelicConsumerGuild {

    private final Relic gold;
    private final Relic silver;

    public PrototypeRelicConsumerGuild(@Qualifier("gold") Relic gold,
                                       @Qualifier("silverRelic") Relic silver) {
        this.gold = gold;
        this.silver = silver;
    }

    public Relic gold() {
        return gold;
    }

    public Relic silver() {
        return silver;
    }
}
