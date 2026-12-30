package dev.realmframework.fixtures.m3protolistener;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;
import dev.realmframework.guilds.OnProclamation;

@Guild(scope = Scope.PROTOTYPE)
public class ProtoListenerGuild {

    public ProtoListenerGuild() {
    }

    @OnProclamation
    public void hear(Object e) {
    }
}
