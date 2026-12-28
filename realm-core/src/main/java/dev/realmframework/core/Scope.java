package dev.realmframework.core;

/**
 * The lifespan of a {@link Guild} bean.
 *
 * <p>{@link #SINGLETON} Guilds are created eagerly when the realm is founded, cached for the
 * lifetime of the realm, and destroyed when the realm closes. {@link #PROTOTYPE} Guilds are not
 * created at boot: every lookup or constructor-injection resolution creates a fresh instance, and
 * the container does not track prototype instances for destruction.
 *
 * <p>Prototype restrictions: a prototype Guild may not declare an {@link OnAbdication} hook
 * (rejected at boot with {@code REALM-DI-007}) and may not declare a public {@link RoyalDecree}
 * route (rejected at boot with {@code REALM-HTTP-005}). Prototypes are excluded from
 * {@link dev.realmframework.core.di.Container#beans()} and therefore from the banner's
 * dragon-target list, though they are counted in
 * {@link dev.realmframework.core.di.Container#definitions()} and the banner's subject count. Each
 * proxied prototype lookup creates a fresh proxy and interceptor with its own per-instance call
 * counters.
 */
public enum Scope {

    /** One eagerly created instance per realm, cached and returned by every lookup. */
    SINGLETON,

    /** A fresh instance on every lookup or injection; never cached and not automatically destroyed. */
    PROTOTYPE
}
