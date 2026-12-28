package dev.realmframework.fixtures.m1lifecycle.prototypeabdication;

import dev.realmframework.core.Guild;
import dev.realmframework.core.OnAbdication;
import dev.realmframework.core.Scope;

@Guild(scope = Scope.PROTOTYPE)
public class TemporaryGuild {

    @OnAbdication
    void farewell() {
    }
}
