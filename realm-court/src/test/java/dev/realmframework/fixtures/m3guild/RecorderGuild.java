package dev.realmframework.fixtures.m3guild;

import dev.realmframework.core.Guild;
import dev.realmframework.guilds.OnProclamation;

import java.util.Collections;
import java.util.List;

@Guild
public class RecorderGuild {

    private final List<Object> events = Collections.synchronizedList(new java.util.ArrayList<>());

    public RecorderGuild() {
    }

    @OnProclamation
    public void hear(Object event) {
        events.add(event);
    }

    public List<Object> events() {
        return events;
    }
}
