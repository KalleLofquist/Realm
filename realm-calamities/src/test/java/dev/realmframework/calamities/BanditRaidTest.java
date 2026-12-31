package dev.realmframework.calamities;

import dev.realmframework.core.Calamity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BanditRaidTest {

    private static final long SEED = 42L;
    private static final String SIGNATURE = "example.Consumer#work(java.lang.String)";

    @AfterEach
    void ensureContextClean() {
        while (BanditEdgeContext.depth() > 0) {
            BanditEdgeContext.pop();
        }
    }

    @Test
    void decisionIsDeterministicPerSeedSignatureAndCallIndex() {
        CalamityRoll.Decision first = BanditRaid.decide(SEED, SIGNATURE, 7L, 0.5);
        CalamityRoll.Decision again = BanditRaid.decide(SEED, SIGNATURE, 7L, 0.5);
        assertEquals(first.roll(), again.roll());
        assertEquals(first.fires(), again.fires());
        assertEquals(CalamityRoll.roll(SEED, Calamity.BANDIT_RAID, SIGNATURE, 7L), first.roll());
        assertEquals(first.roll() < 0.5, first.fires());
        assertTrue(BanditRaid.decide(SEED, SIGNATURE, 0L, 1.0).fires());
        assertFalse(BanditRaid.decide(SEED, SIGNATURE, 0L, 0.0).fires());
        assertFalse(BanditRaid.decide(SEED, SIGNATURE, 999L, 0.0).fires());
    }

    @Test
    void edgeSelectionIsDeterministicInRangeAndIndependentOfProbability() {
        for (int i = 0; i < 64; i++) {
            int index = BanditRaid.selectEdgeIndex(SEED, SIGNATURE, i, 3);
            assertTrue(index >= 0 && index < 3, "index out of range: " + index);
            assertEquals(index, BanditRaid.selectEdgeIndex(SEED, SIGNATURE, i, 3));
        }
        assertThrows(IllegalArgumentException.class,
                () -> BanditRaid.selectEdgeIndex(SEED, SIGNATURE, 0L, 0));
    }

    @Test
    void selectDependencyOrdersByClassNameAndIsStableAcrossInputOrder() {
        List<Class<?>> sorted = List.of(AlphaDep.class, BetaDep.class, GammaDep.class);
        Set<Class<?>> reversed = new LinkedHashSet<>(List.of(GammaDep.class, BetaDep.class, AlphaDep.class));
        for (long callIndex = 0; callIndex < 20; callIndex++) {
            Class<?> selected = BanditRaid.selectDependency(SEED, SIGNATURE, callIndex, reversed);
            int expectedIndex = BanditRaid.selectEdgeIndex(SEED, SIGNATURE, callIndex, 3);
            assertEquals(sorted.get(expectedIndex), selected);
            assertEquals(selected,
                    BanditRaid.selectDependency(SEED, SIGNATURE, callIndex, sorted));
        }
        assertNull(BanditRaid.selectDependency(SEED, SIGNATURE, 0L, List.of()));
        assertNull(BanditRaid.selectDependency(SEED, SIGNATURE, 0L, Set.of()));
        assertNotEquals(
                BanditRaid.selectDependency(SEED, SIGNATURE, 0L, sorted),
                BanditRaid.selectDependency(SEED, SIGNATURE, 1L, sorted),
                "different call indices should vary the selected edge over a small set");
    }

    @Test
    void contextStackIsNestedSafeAndClearedOnPop() {
        assertEquals(0, BanditEdgeContext.depth());
        assertNull(BanditEdgeContext.findCutTo(BetaDep.class));

        BanditEdgeContext.EdgeCut outer = new BanditEdgeContext.EdgeCut(
                Consumer.class, BetaDep.class, "Consumer Guild", "Beta Dep Guild", 0.25);
        BanditEdgeContext.EdgeCut inner = new BanditEdgeContext.EdgeCut(
                Consumer.class, GammaDep.class, "Consumer Guild", "Gamma Dep Guild", 0.75);
        BanditEdgeContext.push(outer);
        assertEquals(1, BanditEdgeContext.depth());
        assertEquals(outer, BanditEdgeContext.findCutTo(BetaDep.class));

        BanditEdgeContext.push(inner);
        assertEquals(2, BanditEdgeContext.depth());
        assertEquals(outer, BanditEdgeContext.findCutTo(BetaDep.class));
        assertEquals(inner, BanditEdgeContext.findCutTo(GammaDep.class));
        assertEquals("Consumer Guild -> Beta Dep Guild", outer.label());

        BanditEdgeContext.pop();
        assertEquals(1, BanditEdgeContext.depth());
        assertNull(BanditEdgeContext.findCutTo(GammaDep.class));
        assertEquals(outer, BanditEdgeContext.findCutTo(BetaDep.class));

        BanditEdgeContext.pop();
        assertEquals(0, BanditEdgeContext.depth());
        assertNull(BanditEdgeContext.findCutTo(BetaDep.class));
        assertThrows(IllegalStateException.class, BanditEdgeContext::pop);
    }

    @Test
    void contextIsIsolatedPerThread() throws Exception {
        BanditEdgeContext.EdgeCut edge = new BanditEdgeContext.EdgeCut(
                Consumer.class, BetaDep.class, "Consumer Guild", "Beta Dep Guild", 0.25);
        BanditEdgeContext.push(edge);
        AtomicBoolean foreignSawCut = new AtomicBoolean(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread other = new Thread(() -> {
            try {
                foreignSawCut.set(BanditEdgeContext.findCutTo(BetaDep.class) != null);
                BanditEdgeContext.push(new BanditEdgeContext.EdgeCut(
                        Consumer.class, GammaDep.class, "Consumer Guild", "Gamma Dep Guild", 0.5));
                if (BanditEdgeContext.findCutTo(GammaDep.class) == null) {
                    throw new AssertionError("own thread must see its own cut");
                }
                BanditEdgeContext.pop();
            } catch (Throwable t) {
                failure.set(t);
            }
        }, "bandit-context-other");
        other.start();
        other.join(2_000L);
        assertNull(failure.get(), "unexpected failure: " + failure.get());
        assertFalse(foreignSawCut.get(), "another thread must not see the cut edge");
        assertEquals(edge, BanditEdgeContext.findCutTo(BetaDep.class),
                "the originating thread keeps its own cut edge");
    }

    static final class Consumer {
    }

    static final class AlphaDep {
    }

    static final class BetaDep {
    }

    static final class GammaDep {
    }
}
