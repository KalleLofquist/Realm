package dev.realmframework.fixtures.m1clock.prototype;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

@Guild(scope = Scope.PROTOTYPE)
public class PrototypeClockGuild {

    private final Clock clock;

    public PrototypeClockGuild(Clock clock) {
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
