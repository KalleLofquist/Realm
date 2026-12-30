package dev.realmframework.fixtures.m3guild;

import dev.realmframework.core.Guild;
import dev.realmframework.guilds.RoyalCalendar;

@Guild
public class CalendarConsumerGuild {

    private final RoyalCalendar calendar;

    public CalendarConsumerGuild(RoyalCalendar calendar) {
        this.calendar = calendar;
    }

    public RoyalCalendar calendar() {
        return calendar;
    }
}
