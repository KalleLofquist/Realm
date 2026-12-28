package dev.realmframework.fixtures.m1scope.duplicatenames;

import dev.realmframework.core.Guild;
import dev.realmframework.core.Scope;

/** Shares the explicit prototype bean name {@code ephemeral} with {@link FoxtrotPrototypeGuild}. */
@Guild(name = "ephemeral", scope = Scope.PROTOTYPE)
public class EchoPrototypeGuild {
}
