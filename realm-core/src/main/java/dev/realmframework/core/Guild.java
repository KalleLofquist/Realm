package dev.realmframework.core;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a concrete class as a Guild: a bean appointed by the realm via constructor injection.
 * A Guild must declare exactly one constructor.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Guild {

    /**
     * The bean name, trimmed. An empty or blank value means the default name: the simple class
     * name with its first character lowercased (for example {@code TreasuryGuild} becomes
     * {@code treasuryGuild}). Names must be unique and are matched case-sensitively.
     */
    String name() default "";

    /**
     * The Guild's lifespan. The default is {@link Scope#SINGLETON}: one eagerly created instance
     * per realm. {@link Scope#PROTOTYPE} Guilds are created fresh on every lookup or injection; see
     * {@link Scope} for prototype restrictions ({@code @OnAbdication} and public
     * {@code @RoyalDecree} routes are not allowed).
     */
    Scope scope() default Scope.SINGLETON;
}
