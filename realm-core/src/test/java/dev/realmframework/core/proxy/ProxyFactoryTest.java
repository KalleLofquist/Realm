package dev.realmframework.core.proxy;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.TerminalInterception;
import dev.realmframework.fixtures.proxy.PlainGuild;
import dev.realmframework.fixtures.proxy.ProxyFixtureKingdom;
import dev.realmframework.fixtures.proxy.SpyGuild;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyFactoryTest {

    @Test
    void proxyIsAssignableToDeclaredTypeAndDelegatesTransparently() {
        PlainGuild real = new PlainGuild();
        Object wrapped = ProxyFactory.wrap(real, TerminalInterception.INSTANCE);

        assertTrue(wrapped instanceof PlainGuild, "proxy must be assignable to the concrete Guild type");
        assertNotEquals(PlainGuild.class, wrapped.getClass(), "proxy must be a generated subclass");

        PlainGuild proxy = (PlainGuild) wrapped;
        assertEquals("Hello, King!", proxy.greet("King"));
        assertEquals(1, real.calls(), "the real method must actually run on the target");
        assertEquals(1, proxy.calls(), "state changes must be visible through the proxy");
    }

    @Test
    void generatedTypesAreCachedPerBeanClass() {
        Object first = ProxyFactory.wrap(new PlainGuild(), TerminalInterception.INSTANCE);
        Object second = ProxyFactory.wrap(new PlainGuild(), TerminalInterception.INSTANCE);
        assertSame(first.getClass(), second.getClass());
        assertEquals("Hello, A!", ((PlainGuild) first).greet("A"));
        assertEquals("Hello, B!", ((PlainGuild) second).greet("B"));
    }

    @Test
    void interceptionChainSeesTheRealTargetAndMethod() throws Throwable {
        PlainGuild real = new PlainGuild();
        List<String> seen = new ArrayList<>();
        Interception recording = invocation -> {
            seen.add(invocation.method().getName());
            assertSame(real, invocation.target());
            return TerminalInterception.INSTANCE.invoke(invocation);
        };
        PlainGuild proxy = (PlainGuild) ProxyFactory.wrap(real, recording);

        assertEquals("Hello, Realm!", proxy.greet("Realm"));
        assertEquals(List.of("greet"), seen);
        assertEquals(1, real.calls());
    }

    @Test
    void objectContractMethodsAreSane() {
        PlainGuild real = new PlainGuild();
        PlainGuild proxy = (PlainGuild) ProxyFactory.wrap(real, TerminalInterception.INSTANCE);

        assertEquals(real.toString(), proxy.toString());
        assertEquals(real.hashCode(), proxy.hashCode());
        assertTrue(proxy.equals(proxy), "equals must be reflexive for the proxy");
        assertTrue(proxy.equals(real), "proxy equals its target");
        // PlainGuild uses Object.equals (identity); target.equals(proxy) is false since they differ
        // in identity — the target's own logic decides, not the proxy.
        assertFalse(real.equals(proxy), "target.equals(proxy) follows the target's own identity equals");
    }

    @Test
    void equalsNullDoesNotThrow() {
        PlainGuild real = new PlainGuild();
        PlainGuild proxy = (PlainGuild) ProxyFactory.wrap(real, TerminalInterception.INSTANCE);
        // null argument must never throw
        assertFalse(proxy.equals(null), "proxy.equals(null) must return false without throwing");
    }

    @Test
    void realmWrapsConcreteGuildWithoutInterface() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(ProxyFixtureKingdom.class)) {
            SpyGuild proxy = handle.bean(SpyGuild.class);

            assertNotNull(proxy);
            assertTrue(proxy instanceof SpyGuild);
            assertNotEquals(SpyGuild.class, proxy.getClass(), "bean declared @UnderSiege must be proxied");
            assertEquals("Hello, Realm!", proxy.greet("Realm"));
            assertEquals(1, proxy.calls());
            assertSame(proxy, handle.bean(SpyGuild.class), "beans are singletons");
        }
    }
}
