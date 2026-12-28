package dev.realmframework.fixtures.m1lifecycle.privatehooks;

import dev.realmframework.core.Kingdom;

import java.util.ArrayList;
import java.util.List;

@Kingdom
public class PrivateHooksKingdom {

    public static final List<String> EVENTS = new ArrayList<>();

    public static void reset() {
        EVENTS.clear();
    }
}
