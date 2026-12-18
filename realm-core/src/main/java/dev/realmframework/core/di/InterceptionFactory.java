package dev.realmframework.core.di;

import dev.realmframework.core.Interception;

/**
 * Builds the interception chain for a Guild that is subject to calamities.
 */
@FunctionalInterface
public interface InterceptionFactory {

    Interception createChain(Class<?> beanClass, String guildDisplayName);
}
