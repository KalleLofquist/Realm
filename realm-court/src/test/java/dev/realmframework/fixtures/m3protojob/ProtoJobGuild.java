package dev.realmframework.fixtures.m3protojob;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.guilds.CalendarJob;

@Guild(scope = Scope.PROTOTYPE)
public class ProtoJobGuild {

    public ProtoJobGuild() {
    }

    @CalendarJob(fixedRateMillis = 1)
    public void tick() {
    }
}
