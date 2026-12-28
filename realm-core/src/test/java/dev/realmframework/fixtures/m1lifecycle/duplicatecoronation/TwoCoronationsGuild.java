package dev.realmframework.fixtures.m1lifecycle.duplicatecoronation;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnCoronation;

@Guild
public class TwoCoronationsGuild {

    @OnCoronation
    void first() {
    }

    @OnCoronation
    void second() {
    }
}
