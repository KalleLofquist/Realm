package dev.realmframework.fixtures.m1names.duplicatedefault;

import dev.realmframework.core.Guild;

/** Explicit name collides with the default name of {@link AlphaGuild}. */
@Guild(name = "alphaGuild")
public class ShadowGuild {
}
