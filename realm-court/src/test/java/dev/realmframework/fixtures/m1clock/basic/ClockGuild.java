package dev.realmframework.fixtures.m1clock.basic;

import dev.realmframework.core.Guild;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

@Guild
public class ClockGuild {

    private final Clock clock;

    public ClockGuild(Clock clock) {
        this.clock = clock;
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
}
