package dev.realmframework.fixtures.m1prototyperoute.decree;

import dev.realmframework.core.Kingdom;

import java.util.ArrayList;
import java.util.List;

@Kingdom
public class PrototypeDecreeKingdom {

    public static final List<String> ABDICATIONS = new ArrayList<>();

    public static void reset() {
        ABDICATIONS.clear();
    }
}
