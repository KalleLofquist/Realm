package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1qualifier.prototypes.GoldRelicPrototypeGuild;
import dev.realmframework.fixtures.m1qualifier.prototypes.PrototypeRelicConsumerGuild;
import dev.realmframework.fixtures.m1qualifier.prototypes.QualifierPrototypeKingdom;
import dev.realmframework.fixtures.m1qualifier.prototypes.Relic;
import dev.realmframework.fixtures.m1qualifier.prototypes.RelicConsumerGuild;
import dev.realmframework.fixtures.m1qualifier.prototypes.SilverRelicPrototypeGuild;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 prototype injection via constructor {@code @Qualifier}: candidates are distinguished by a
 * class qualifier and by bean name, and every injection or lookup creates a fresh prototype.
 */
class PrototypeQualifierTest {

    private String savedProbability;
    private String savedBanner;

    @BeforeEach
    void setUp() {
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        savedBanner = System.getProperty(Realm.BANNER_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
        GoldRelicPrototypeGuild.reset();
        SilverRelicPrototypeGuild.reset();
    }

    @AfterEach
    void tearDown() {
        GoldRelicPrototypeGuild.reset();
        SilverRelicPrototypeGuild.reset();
        restoreProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        restoreProperty(Realm.BANNER_PROPERTY, savedBanner);
    }

    @Test
    void qualifiedPrototypeInjectionSelectsCandidateAndCreatesFreshInstancePerLookup() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(QualifierPrototypeKingdom.class)) {
            assertEquals(1, GoldRelicPrototypeGuild.createdCount(),
                    "the singleton consumer receives one fresh gold prototype during boot");
            assertEquals(1, SilverRelicPrototypeGuild.createdCount(),
                    "the singleton consumer receives one fresh silver prototype during boot");

            RelicConsumerGuild consumer = handle.bean(RelicConsumerGuild.class);
            assertSame(consumer, handle.bean(RelicConsumerGuild.class), "the consumer is a singleton");
            assertInstanceOf(GoldRelicPrototypeGuild.class, consumer.gold());
            assertInstanceOf(SilverRelicPrototypeGuild.class, consumer.silver());
            assertEquals("gold-1", consumer.gold().relic());
            assertEquals("silver-1", consumer.silver().relic());

            PrototypeRelicConsumerGuild first = handle.bean(PrototypeRelicConsumerGuild.class);
            PrototypeRelicConsumerGuild second = handle.bean(PrototypeRelicConsumerGuild.class);
            assertNotSame(first, second, "each prototype consumer lookup is a fresh instance");
            assertInstanceOf(GoldRelicPrototypeGuild.class, first.gold());
            assertInstanceOf(SilverRelicPrototypeGuild.class, first.silver());
            assertInstanceOf(GoldRelicPrototypeGuild.class, second.gold());
            assertInstanceOf(SilverRelicPrototypeGuild.class, second.silver());
            assertNotSame(first.gold(), second.gold(),
                    "every injection creates a fresh gold prototype");
            assertNotSame(first.silver(), second.silver(),
                    "every injection creates a fresh silver prototype");
            assertEquals("gold-2", first.gold().relic());
            assertEquals("silver-2", first.silver().relic());
            assertEquals("gold-3", second.gold().relic());
            assertEquals("silver-3", second.silver().relic());
            assertEquals(3, GoldRelicPrototypeGuild.createdCount());
            assertEquals(3, SilverRelicPrototypeGuild.createdCount());

            Relic byName = (Relic) handle.bean("silverRelic");
            assertInstanceOf(SilverRelicPrototypeGuild.class, byName);
            assertEquals("silver-4", byName.relic(), "bean-name resolution selects the silver prototype");
            assertEquals(4, SilverRelicPrototypeGuild.createdCount());
            assertEquals(3, GoldRelicPrototypeGuild.createdCount(),
                    "looking up the silver prototype must not create another gold prototype");

            Container container = ((RealmRuntime) handle).container();
            Container.Definition goldDefinition = definitionOf(container, GoldRelicPrototypeGuild.class);
            assertEquals("gold", goldDefinition.qualifier());
            assertEquals("goldRelicPrototypeGuild", goldDefinition.name());
            Container.Definition silverDefinition = definitionOf(container, SilverRelicPrototypeGuild.class);
            assertNull(silverDefinition.qualifier());
            assertEquals("silverRelic", silverDefinition.name());
            assertTrue(container.beans().stream().noneMatch(bean -> bean.type() == GoldRelicPrototypeGuild.class));
        }
    }

    private static Container.Definition definitionOf(Container container, Class<?> type) {
        return container.definitions().stream()
                .filter(definition -> definition.type() == type)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No definition for " + type.getName()));
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }
}
