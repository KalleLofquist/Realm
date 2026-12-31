package dev.realmframework.fixtures.m4bandit.prototype;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

@Guild(scope = Scope.PROTOTYPE)
public class BanditPrototypeDependencyGuild {

    public String work(String value) {
        return "proto-dep:" + value;
    }
}
