package dev.realmframework.fixtures.m3guild;

import dev.realmframework.core.Guild;
import dev.realmframework.guilds.CalendarJob;

import java.util.concurrent.CountDownLatch;

@Guild
public class CalendarGuild {

    public static volatile CountDownLatch latch;

    public CalendarGuild() {
    }

    @CalendarJob(fixedRateMillis = 20)
    public void tick() {
        CountDownLatch l = latch;
        if (l != null) {
            l.countDown();
        }
    }
}
