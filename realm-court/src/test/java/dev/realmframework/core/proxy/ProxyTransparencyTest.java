package dev.realmframework.core.proxy;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.TerminalInterception;
import dev.realmframework.core.di.Container;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.proxy.PlainGuild;
import dev.realmframework.fixtures.proxy.ProxyFixtureKingdom;
import dev.realmframework.fixtures.proxy.SpyGuild;
import dev.realmframework.fixtures.treasury.TreasuryFixtureDecree;
import dev.realmframework.fixtures.treasury.TreasuryFixtureGuild;
import dev.realmframework.fixtures.treasury.TreasuryFixtureKingdom;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Transparency checks the existing proxy tests miss: state mutation round-trips, map/set key
 * behaviour, and the fact that the generated subclass has a different {@code getClass()} without
 * confusing the framework's own bookkeeping.
 */
class ProxyTransparencyTest {

    @Test
    void mutatingThroughTheProxyIsVisibleToTheTargetAndTheNextCall() {
        PlainGuild target = new PlainGuild();
        PlainGuild proxy = (PlainGuild) ProxyFactory.wrap(target, TerminalInterception.INSTANCE);

        assertEquals("Hello, A!", proxy.greet("A"));
        assertEquals(1, target.calls(), "the target must have executed the call");
        assertEquals(1, proxy.calls(), "the proxy must observe the mutated target state");

        assertEquals("Hello, B!", proxy.greet("B"));
        assertEquals(2, target.calls());
        assertEquals(2, proxy.calls(), "state must persist across calls through the proxy");
    }

    @Test
    void proxyIsUsableAsAHashMapKeyAndHashSetMember() {
        PlainGuild target = new PlainGuild();
        PlainGuild proxy = (PlainGuild) ProxyFactory.wrap(target, TerminalInterception.INSTANCE);

        assertEquals(target.hashCode(), proxy.hashCode());
        assertEquals(target.toString(), proxy.toString());

        Map<PlainGuild, String> map = new HashMap<>();
        map.put(proxy, "treasury");
        assertEquals("treasury", map.get(proxy));
        assertEquals(1, map.size());
        map.put(proxy, "archive");
        assertEquals(1, map.size(), "the proxy must be a stable key");
        assertEquals("archive", map.get(proxy));

        Set<PlainGuild> set = new HashSet<>();
        assertTrue(set.add(proxy));
        assertTrue(set.contains(proxy));
        assertFalse(set.add(proxy), "adding the same proxy twice must not grow the set");
        assertEquals(1, set.size());
    }

    @Test
    void generatedClassDiffersButFrameworkKeysOnTheDeclaredType() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(ProxyFixtureKingdom.class)) {
            Container.Bean bean = containerOf(handle).beans().stream()
                    .filter(candidate -> candidate.type() == SpyGuild.class)
                    .findFirst()
                    .orElseThrow();

            assertSame(SpyGuild.class, bean.type(), "framework bookkeeping must use the declared type");
            assertNotEquals(SpyGuild.class, bean.instance().getClass(),
                    "the bean instance is a generated subclass");
            assertTrue(bean.intercepted());
            assertTrue(SpyGuild.class.isInstance(bean.instance()),
                    "the generated subclass must be assignable to the concrete Guild type");

            SpyGuild proxy = containerOf(handle).get(SpyGuild.class);
            assertSame(proxy, containerOf(handle).get(SpyGuild.class));
            assertEquals("Hello, Realm!", proxy.greet("Realm"));
            assertEquals(1, proxy.calls());
        }
    }

    @Test
    void routesKeepWorkingWhenTheInjectedDependencyIsAProxy() {
        try (RealmHandle handle = Realm.builder().seed(42).banner(Banner.OFF)
                .establish(TreasuryFixtureKingdom.class)) {
            Container.Bean treasury = containerOf(handle).beans().stream()
                    .filter(candidate -> candidate.type() == TreasuryFixtureGuild.class)
                    .findFirst()
                    .orElseThrow();
            assertTrue(treasury.intercepted());
            assertNotEquals(TreasuryFixtureGuild.class, treasury.instance().getClass());

            // The decree holds the proxy; calling through it must still reach the real Guild.
            TreasuryFixtureDecree decree = containerOf(handle).get(TreasuryFixtureDecree.class);
            assertEquals("king", decree.getTreasury("king").holder());
            assertEquals(1000, decree.getTreasury("king").amount());
        }
    }

    private static Container containerOf(RealmHandle handle) {
        return ((RealmRuntime) handle).container();
    }
}
