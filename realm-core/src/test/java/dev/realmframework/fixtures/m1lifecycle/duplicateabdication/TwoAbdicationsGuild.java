package dev.realmframework.fixtures.m1lifecycle.duplicateabdication;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;

@Guild
public class TwoAbdicationsGuild {

    @OnAbdication
    void first() {
    }

    @OnAbdication
    void second() {
    }
}
