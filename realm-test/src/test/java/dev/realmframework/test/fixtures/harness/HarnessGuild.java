package dev.realmframework.test.fixtures.harness;

import dev.realmframework.core.Guild;
import dev.realmframework.core.config.Edicts;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

@Guild
public class HarnessGuild {

    private final Clock clock;
    private final Edicts edicts;

    public HarnessGuild(Clock clock, Edicts edicts) {
        this.clock = clock;
        this.edicts = edicts;
    }

    public Clock clock() {
        return clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public ZoneId zone() {
        return clock.getZone();
    }

    public String greeting() {
        return edicts.get("harness.greeting");
    }
}
