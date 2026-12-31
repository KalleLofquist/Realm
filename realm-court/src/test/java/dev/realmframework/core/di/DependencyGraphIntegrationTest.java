package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1clock.basic.ClockGuild;
import dev.realmframework.fixtures.m1clock.basic.ClockKingdom;
import dev.realmframework.fixtures.m1qualifier.basic.CopperCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.GoldCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.QualifierBasicKingdom;
import dev.realmframework.fixtures.m1qualifier.basic.SilverCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.TreasuryConsumerGuild;
import dev.realmframework.fixtures.wiring.AlphaGuild;
import dev.realmframework.fixtures.wiring.BetaGuild;
import dev.realmframework.fixtures.wiring.GammaGuild;
import dev.realmframework.fixtures.wiring.WiringKingdom;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DependencyGraphIntegrationTest {

    @Test
    void containerExposesResolvedDirectGuildEdgesBeforeProxyingHappens() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(WiringKingdom.class)) {
            Map<Class<?>, Set<Class<?>>> graph =
                    ((RealmRuntime) handle).container().dependencyGraph();
            assertEquals(Set.of(BetaGuild.class), graph.get(AlphaGuild.class));
            assertEquals(Set.of(GammaGuild.class), graph.get(BetaGuild.class));
            assertEquals(Set.of(), graph.get(GammaGuild.class));
            assertEquals(List.of(BetaGuild.class), new ArrayList<>(graph.get(AlphaGuild.class)));
        }
    }

    @Test
    void qualifierAndInterfaceEdgesResolveToConcreteGuildsAndProvidedBeansAreExcluded() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(QualifierBasicKingdom.class)) {
            Map<Class<?>, Set<Class<?>>> graph =
                    ((RealmRuntime) handle).container().dependencyGraph();
            Set<Class<?>> coinEdges = graph.get(TreasuryConsumerGuild.class);
            assertEquals(Set.of(GoldCoinGuild.class, SilverCoinGuild.class, CopperCoinGuild.class),
                    coinEdges);
            assertEquals(List.of(CopperCoinGuild.class, GoldCoinGuild.class, SilverCoinGuild.class),
                    new ArrayList<>(coinEdges), "edge sets are deterministically sorted by class name");
        }
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(ClockKingdom.class)) {
            Map<Class<?>, Set<Class<?>>> graph =
                    ((RealmRuntime) handle).container().dependencyGraph();
            assertEquals(Set.of(), graph.get(ClockGuild.class),
                    "provided framework beans are not Guild dependency edges");
        }
    }
}
