package dev.realmframework.fixtures.m1lifecycle.coronationfail;

import dev.realmframework.core.Kingdom;

import java.util.ArrayList;
import java.util.List;

@Kingdom
public class CoronationFailKingdom {

    public static final List<String> ABDICATIONS = new ArrayList<>();

    public static void reset() {
        ABDICATIONS.clear();
    }
}
