package dev.realmframework.fixtures.proxy;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.UnderSiege;

/**
 * Concrete Guild with no interface. PLAGUE is inert in M0, so the bean is proxied but the dragon
 * never rolls on it.
 */
@Guild
@UnderSiege(calamities = Calamity.PLAGUE)
public class SpyGuild {

    private int calls;

    public String greet(String name) {
        calls++;
        return "Hello, " + name + "!";
    }

    public int calls() {
        return calls;
    }
}
