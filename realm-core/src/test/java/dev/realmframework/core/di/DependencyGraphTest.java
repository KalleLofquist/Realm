package dev.realmframework.core.di;

import dev.realmframework.core.Calamity;
import dev.realmframework.core.Guild;
import dev.realmframework.core.Interception;
import dev.realmframework.core.Qualifier;
import dev.realmframework.core.UnderSiege;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.Diagnostics;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DependencyGraphTest {

    @Test
    void recordsDirectResolvedGuildEdgesSortedAndExcludesProvidedBeans() {
        Diagnostics diagnostics = quietDiagnostics();
        Container container = new Container(
                List.of(Leaf.class, Middle.class, Top.class, ContractImpl.class,
                        ContractConsumer.class, GoldCoin.class, SilverCoin.class, Mint.class,
                        Clocked.class, Blanks.class, AmbiguousConsumer.class),
                diagnostics,
                terminalFactory(),
                Map.of(Clock.class, Clock.systemUTC()));

        Map<Class<?>, Set<Class<?>>> graph = container.dependencyGraph();

        assertEquals(Set.of(), graph.get(Leaf.class));
        assertEquals(Set.of(Leaf.class), graph.get(Middle.class));
        assertEquals(Set.of(Leaf.class, Middle.class), graph.get(Top.class));
        assertEquals(List.of(Leaf.class, Middle.class),
                new ArrayList<>(graph.get(Top.class)),
                "edge sets are sorted by class name");
        assertEquals(Set.of(ContractImpl.class), graph.get(ContractConsumer.class),
                "interface dependency resolves to the unique concrete Guild");
        assertEquals(Set.of(GoldCoin.class), graph.get(Mint.class),
                "parameter @Qualifier picks the matching class-level qualifier");
        assertEquals(Set.of(ContractImpl.class), graph.get(Blanks.class),
                "blank parameter @Qualifier is treated as absent");
        assertEquals(Set.of(Leaf.class), graph.get(Clocked.class),
                "provided framework bean parameters are excluded from Guild edges");
        assertEquals(Set.of(), graph.get(AmbiguousConsumer.class),
                "ambiguous or missing candidates are skipped rather than failing graph building");
        assertFalse(graph.containsKey(Clock.class), "provided beans are not graph keys");
    }

    @Test
    void defaultRequiresInterceptionMatchesUnderSiegeAndOverrideWidensIt() throws Exception {
        InterceptionFactory defaultFactory = terminalFactory();
        assertTrue(defaultFactory.requiresInterception(Besieged.class));
        assertFalse(defaultFactory.requiresInterception(Plain.class));

        Interception passthrough = invocation -> invocation.method()
                .invoke(invocation.target(), invocation.args());
        InterceptionFactory widened = new InterceptionFactory() {
            @Override
            public Interception createChain(Class<?> beanClass, String guildDisplayName) {
                return passthrough;
            }

            @Override
            public boolean requiresInterception(Class<?> beanClass) {
                return beanClass == Plain.class || beanClass.isAnnotationPresent(UnderSiege.class);
            }
        };
        Container plainDefault = new Container(List.of(Plain.class), quietDiagnostics(),
                terminalFactory());
        plainDefault.initialize();
        assertFalse(plainDefault.beans().iterator().next().intercepted(),
                "default factory leaves a plain Guild unwrapped");
        plainDefault.close();

        Container widenedContainer = new Container(List.of(Plain.class, Besieged.class),
                quietDiagnostics(), widened);
        widenedContainer.initialize();
        Container.Bean plainBean = widenedContainer.beans().stream()
                .filter(bean -> bean.type() == Plain.class).findFirst().orElseThrow();
        Container.Bean besiegedBean = widenedContainer.beans().stream()
                .filter(bean -> bean.type() == Besieged.class).findFirst().orElseThrow();
        assertTrue(plainBean.intercepted(), "overridden requiresInterception proxies the plain Guild");
        assertTrue(besiegedBean.intercepted());
        assertEquals("ping", ((Plain) plainBean.instance()).ping());
        assertNotEquals(Plain.class, plainBean.instance().getClass());
        widenedContainer.close();
    }

    private static InterceptionFactory terminalFactory() {
        return (beanClass, guildDisplayName) -> invocation -> invocation.method()
                .invoke(invocation.target(), invocation.args());
    }

    private static Diagnostics quietDiagnostics() {
        return new Diagnostics(new Advisor(), new PrintStream(OutputStream.nullOutputStream()));
    }

    public interface Contract {
        String ping();
    }

    @Guild
    public static class ContractImpl implements Contract {
        @Override
        public String ping() {
            return "contract";
        }
    }

    @Guild
    public static class Leaf {
        public String leaf() {
            return "leaf";
        }
    }

    @Guild
    public static class Middle {
        private final Leaf leaf;

        public Middle(Leaf leaf) {
            this.leaf = leaf;
        }

        public String middle() {
            return leaf.leaf();
        }
    }

    @Guild
    public static class Top {
        private final Middle middle;
        private final Leaf leaf;

        public Top(Middle middle, Leaf leaf) {
            this.middle = middle;
            this.leaf = leaf;
        }

        public String top() {
            return middle.middle() + leaf.leaf();
        }
    }

    @Guild
    public static class ContractConsumer {
        private final Contract contract;

        public ContractConsumer(Contract contract) {
            this.contract = contract;
        }

        public String use() {
            return contract.ping();
        }
    }

    public interface Coin {
        String kind();
    }

    @Guild
    @Qualifier("gold")
    public static class GoldCoin implements Coin {
        @Override
        public String kind() {
            return "gold";
        }
    }

    @Guild
    @Qualifier("silver")
    public static class SilverCoin implements Coin {
        @Override
        public String kind() {
            return "silver";
        }
    }

    @Guild
    public static class Mint {
        private final Coin coin;

        public Mint(@Qualifier(" gold ") Coin coin) {
            this.coin = coin;
        }

        public String mint() {
            return coin.kind();
        }
    }

    @Guild
    public static class Clocked {
        private final Clock clock;
        private final Leaf leaf;

        public Clocked(Clock clock, Leaf leaf) {
            this.clock = clock;
            this.leaf = leaf;
        }

        public String describe() {
            return clock.getZone().getId() + leaf.leaf();
        }
    }

    @Guild
    public static class Blanks {
        private final Contract contract;

        public Blanks(@Qualifier("   ") Contract contract) {
            this.contract = contract;
        }

        public String use() {
            return contract.ping();
        }
    }

    public interface Ambiguous {
        String id();
    }

    @Guild
    public static class AmbiguousOne implements Ambiguous {
        @Override
        public String id() {
            return "one";
        }
    }

    @Guild
    public static class AmbiguousTwo implements Ambiguous {
        @Override
        public String id() {
            return "two";
        }
    }

    public interface Missing {
        String id();
    }

    @Guild
    public static class AmbiguousConsumer {
        private final Ambiguous ambiguous;
        private final Missing missing;

        public AmbiguousConsumer(Ambiguous ambiguous, Missing missing) {
            this.ambiguous = ambiguous;
            this.missing = missing;
        }

        public String both() {
            return ambiguous.id() + missing.id();
        }
    }

    @Guild
    public static class Plain {
        public String ping() {
            return "ping";
        }
    }

    @Guild
    @UnderSiege(calamities = Calamity.DRAGON_ATTACK)
    public static class Besieged {
        public String ping() {
            return "ping";
        }
    }
}
