package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.m1qualifier.blankparam.BlankParamConsumerGuild;
import dev.realmframework.fixtures.m1qualifier.blankparam.OnlySealGuild;
import dev.realmframework.fixtures.m1qualifier.blankparam.QualifierBlankParamKingdom;
import dev.realmframework.fixtures.m1qualifier.blankparamambiguous.QualifierBlankParamAmbiguousKingdom;
import dev.realmframework.fixtures.m1qualifier.trimming.BlankClassQualifierMintGuild;
import dev.realmframework.fixtures.m1qualifier.trimming.QualifierTrimmingKingdom;
import dev.realmframework.fixtures.m1qualifier.trimming.TrimmedGoldMintGuild;
import dev.realmframework.fixtures.m1qualifier.trimming.TrimmingConsumerGuild;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 qualifier edge cases: values are trimmed, blank values are absent on both classes and
 * parameters, and a class-level qualifier never renames the bean.
 */
class QualifierTrimmingTest {

    private String savedProbability;
    private String savedBanner;

    @BeforeEach
    void setUp() {
        savedProbability = System.getProperty(DragonAttack.PROBABILITY_PROPERTY);
        savedBanner = System.getProperty(Realm.BANNER_PROPERTY);
        System.setProperty(DragonAttack.PROBABILITY_PROPERTY, "0.0");
    }

    @AfterEach
    void tearDown() {
        restoreProperty(DragonAttack.PROBABILITY_PROPERTY, savedProbability);
        restoreProperty(Realm.BANNER_PROPERTY, savedBanner);
    }

    @Test
    void trimmedClassAndParameterQualifiersMatchWhileBlankClassFallsBackToBeanName() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(QualifierTrimmingKingdom.class)) {
            Container container = ((RealmRuntime) handle).container();
            TrimmedGoldMintGuild gold = handle.bean(TrimmedGoldMintGuild.class);
            BlankClassQualifierMintGuild blankClass = handle.bean(BlankClassQualifierMintGuild.class);
            TrimmingConsumerGuild consumer = handle.bean(TrimmingConsumerGuild.class);

            assertSame(gold, consumer.gold(),
                    "parameter @Qualifier(\" gold \") trims to match class @Qualifier(\"  gold  \")");
            assertSame(blankClass, consumer.byBeanName(),
                    "blank class @Qualifier is absent so the parameter matches by bean name");

            Container.Definition goldDefinition = definitionOf(container, TrimmedGoldMintGuild.class);
            assertEquals("gold", goldDefinition.qualifier(),
                    "Definition.qualifier() reflects the trimmed class qualifier");
            assertEquals("trimmedGoldMintGuild", goldDefinition.name(),
                    "a class qualifier must not rename the bean");

            Container.Definition blankDefinition = definitionOf(container, BlankClassQualifierMintGuild.class);
            assertNull(blankDefinition.qualifier(), "a blank class qualifier means absent");
            assertEquals("blankClassQualifierMintGuild", blankDefinition.name());

            assertSame(gold, handle.bean("trimmedGoldMintGuild"));
            assertSame(gold, container.get("trimmedGoldMintGuild"));

            RealmDispute dispute = assertThrows(RealmDispute.class, () -> handle.bean("gold"));
            assertEquals(DiagnosticCodes.DI_MISSING_BEAN, dispute.diagnostic().code());
            assertTrue(dispute.getMessage().contains("REALM-DI-001"), dispute.getMessage());
            assertTrue(dispute.diagnostic().technical().contains("gold"), dispute.diagnostic().technical());
            assertFalse(dispute.diagnostic().remedy().isBlank());
        }
    }

    @Test
    void blankParameterQualifierResolvesSingleCandidateUnqualified() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF)
                .establish(QualifierBlankParamKingdom.class)) {
            OnlySealGuild only = handle.bean(OnlySealGuild.class);
            BlankParamConsumerGuild consumer = handle.bean(BlankParamConsumerGuild.class);

            assertSame(only, consumer.seal(),
                    "blank parameter @Qualifier is absent and resolves the single candidate unqualified");
            assertEquals("only", consumer.seal().mark());

            Container container = ((RealmRuntime) handle).container();
            assertEquals("only", definitionOf(container, OnlySealGuild.class).qualifier());
        }
    }

    @Test
    void blankParameterQualifierStaysAmbiguousWhenSeveralCandidatesExist() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF)
                        .establish(QualifierBlankParamAmbiguousKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_AMBIGUOUS_BEAN, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-002"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("Stamp"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("FirstStampGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("SecondStampGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("NeedsStampGuild"), diagnostic.technical());
        assertFalse(diagnostic.technical().contains("@Qualifier("),
                "a blank parameter qualifier must be treated as unqualified: " + diagnostic.technical());
        assertFalse(diagnostic.medieval().isBlank());
        assertFalse(diagnostic.remedy().isBlank());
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
