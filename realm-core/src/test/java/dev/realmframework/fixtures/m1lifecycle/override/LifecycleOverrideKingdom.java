package dev.realmframework.fixtures.m1lifecycle.override;

import dev.realmframework.core.Kingdom;

import java.util.ArrayList;
import java.util.List;

@Kingdom
public class LifecycleOverrideKingdom {

    public static final List<String> EVENTS = new ArrayList<>();
    public static Object coronationInstance;
    public static Object abdicationInstance;

    public static void reset() {
        EVENTS.clear();
        coronationInstance = null;
        abdicationInstance = null;
    }
}
