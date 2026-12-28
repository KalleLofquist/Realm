package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.diagnostics.Severity;
import dev.realmframework.fixtures.m1qualifier.basic.CopperCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.GoldCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.QualifierBasicKingdom;
import dev.realmframework.fixtures.m1qualifier.basic.SilverCoinGuild;
import dev.realmframework.fixtures.m1qualifier.basic.TreasuryConsumerGuild;
import dev.realmframework.fixtures.m1qualifier.multi.QualifierMultiKingdom;
import dev.realmframework.fixtures.m1qualifier.nomatch.QualifierNoMatchKingdom;
import dev.realmframework.fixtures.m1qualifier.precedence.QualifierPrecedenceKingdom;
import dev.realmframework.fixtures.m1qualifier.unqualified.QualifierUnqualifiedKingdom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * M1 qualifiers: parameter qualifiers select by class-level {@code @Qualifier} or else bean
 * name, missing/multiple matches mention the qualifier, and an unqualified parameter stays
 * ambiguous when several candidates exist.
 */
class QualifierTest {

    @Test
    void parameterQualifierSelectsByClassQualifierAndByBeanName() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(QualifierBasicKingdom.class)) {
            TreasuryConsumerGuild consumer = handle.bean(TreasuryConsumerGuild.class);
            assertSame(handle.bean(GoldCoinGuild.class), consumer.gold(),
                    "@Qualifier(\"gold\") selects the class-qualified Guild");
            assertSame(handle.bean(SilverCoinGuild.class), consumer.byName(),
                    "@Qualifier(\"silverMint\") selects the Guild with that bean name");
            assertSame(handle.bean(CopperCoinGuild.class), consumer.byDefaultName(),
                    "@Qualifier(\"copperCoinGuild\") selects the Guild by its default bean name");
            assertEquals("gold", consumer.gold().source());
            assertEquals("silver", consumer.byName().source());
            assertEquals("copper", consumer.byDefaultName().source());
        }
    }

    @Test
    void classQualifierTakesPrecedenceOverBeanName() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(QualifierPrecedenceKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_MISSING_BEAN, diagnostic.code());
        assertTrue(dispute.getMessage().contains("REALM-DI-001"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@Qualifier(\"alias\")"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("AliasSeekerGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("Badge"), diagnostic.technical());
    }

    @Test
    void qualifierWithNoMatchFailsWithRealmDi001MentioningQualifier() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(QualifierNoMatchKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_MISSING_BEAN, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-001"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@Qualifier(\"bronze\")"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("RefusingGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("Relic"), diagnostic.technical());
        assertTrue(diagnostic.medieval().contains("bronze"), diagnostic.medieval());
        assertTrue(diagnostic.remedy().contains("bronze"), diagnostic.remedy());
    }

    @Test
    void qualifierMatchingMultipleCandidatesFailsWithRealmDi002MentioningQualifier() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(QualifierMultiKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_AMBIGUOUS_BEAN, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-002"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("@Qualifier(\"dup\")"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("FirstStandardGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("SecondStandardGuild"), diagnostic.technical());
        assertTrue(diagnostic.medieval().contains("dup"), diagnostic.medieval());
        assertTrue(diagnostic.remedy().contains("dup"), diagnostic.remedy());
    }

    @Test
    void unqualifiedParameterStaysAmbiguousWhenMultipleCandidatesExist() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(QualifierUnqualifiedKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_AMBIGUOUS_BEAN, diagnostic.code());
        assertEquals(Severity.ERROR, diagnostic.severity());
        assertTrue(dispute.getMessage().contains("REALM-DI-002"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("NeedsHeraldGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("OneHeraldGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("TwoHeraldGuild"), diagnostic.technical());
        assertFalse(diagnostic.technical().contains("@Qualifier("),
                "an unqualified ambiguity must not mention a qualifier: " + diagnostic.technical());
    }
}
