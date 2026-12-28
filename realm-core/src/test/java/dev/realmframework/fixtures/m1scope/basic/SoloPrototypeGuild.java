package dev.realmframework.fixtures.m1scope.basic;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;
import dev.realmframework.core.Scope;

import java.util.ArrayList;
import java.util.List;

/** A prototype with an id counter and a coronation hook, to observe creation and hook timing. */
@Guild(scope = Scope.PROTOTYPE)
public class SoloPrototypeGuild {

    private static final List<String> CORONATIONS = new ArrayList<>();
    private static int created;

    private final int id;

    public SoloPrototypeGuild() {
        id = ++created;
    }

    @OnCoronation
    void crowned() {
        CORONATIONS.add("crowned-" + id);
    }

    public int id() {
        return id;
    }

    public static int createdCount() {
        return created;
    }

    public static List<String> coronations() {
        return List.copyOf(CORONATIONS);
    }

    public static void reset() {
        created = 0;
        CORONATIONS.clear();
    }
}
