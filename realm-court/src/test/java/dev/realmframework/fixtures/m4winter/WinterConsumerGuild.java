package dev.realmframework.fixtures.m4winter;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Winter-covered consumer that calls a dependency NOT covered by winter.
 * When consumer is under full winter ramp, its own dragon scales; but the
 * dependency's dragon should fire at full base probability (not winter-scaled).
 */
@Guild
@UnderSiege(calamities = Calamity.WINTER_IS_COMING)
public class WinterConsumerGuild {

    private final WinterDependencyGuild dependency;

    public WinterConsumerGuild(WinterDependencyGuild dependency) {
        this.dependency = dependency;
    }

    public String callDependency(String value) {
        return dependency.work(value);
    }
}
