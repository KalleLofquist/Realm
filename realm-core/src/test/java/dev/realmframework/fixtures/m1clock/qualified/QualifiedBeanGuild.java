package dev.realmframework.fixtures.m1clock.qualified;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Qualifier;
import dev.realmframework.core.config.Edicts;

import java.time.Clock;

@Guild
public class QualifiedBeanGuild {

    private final Clock clock;
    private final Edicts edicts;

    public QualifiedBeanGuild(
            @Qualifier("ignored-clock") Clock clock,
            @Qualifier("ignored-edicts") Edicts edicts) {
        this.clock = clock;
        this.edicts = edicts;
    }

    public Clock clock() {
        return clock;
    }

    public Edicts edicts() {
        return edicts;
    }
}
