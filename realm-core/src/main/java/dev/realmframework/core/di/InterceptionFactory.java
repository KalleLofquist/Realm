package dev.realmframework.core.di;

import dev.realmframework.core.Interception;
import dev.realmframework.core.calamity.UnderSiegeInspector;

/**
 * Builds the interception chain for a Guild that is subject to calamities.
 */
@FunctionalInterface
public interface InterceptionFactory {

    Interception createChain(Class<?> beanClass, String guildDisplayName);

    /**
     * Whether the given bean type should be wrapped by a proxy. By default only Guilds declaring
     * {@code @UnderSiege} on the class or a method require interception; the calamity engine widens
     * this to dependency Guilds that are the target of a Bandit Raid edge.
     */
    default boolean requiresInterception(Class<?> beanClass) {
        return UnderSiegeInspector.applies(beanClass);
    }
}
