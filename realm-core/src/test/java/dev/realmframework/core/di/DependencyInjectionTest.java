package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmDispute;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.diagnostics.DiagnosticCodes;
import dev.realmframework.core.diagnostics.RealmDiagnostic;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.ambiguous.AmbiguousKingdom;
import dev.realmframework.fixtures.cycle.CycleKingdom;
import dev.realmframework.fixtures.missing.MissingKingdom;
import dev.realmframework.fixtures.wiring.AlphaGuild;
import dev.realmframework.fixtures.wiring.BetaGuild;
import dev.realmframework.fixtures.wiring.GammaGuild;
import dev.realmframework.fixtures.wiring.WiringKingdom;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DependencyInjectionTest {

    @Test
    void resolvesBeansInDependencyOrder() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(WiringKingdom.class)) {
            RealmRuntime runtime = (RealmRuntime) handle;
            Container container = runtime.container();

            AlphaGuild alpha = handle.bean(AlphaGuild.class);
            assertEquals("alpha(beta(gamma))", alpha.describe());
            assertSame(alpha, handle.bean(AlphaGuild.class), "beans are singletons");
            assertNotNull(handle.bean(BetaGuild.class));
            assertNotNull(handle.bean(GammaGuild.class));
            assertEquals(3, container.beans().size());
            assertTrue(container.beans().stream().noneMatch(Container.Bean::intercepted),
                    "beans without @UnderSiege must not be proxied");
        }
    }

    @Test
    void circularDependencyFailsFastWithRenderedChain() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(CycleKingdom.class));

        assertEquals(DiagnosticCodes.DI_CIRCULAR_DEPENDENCY, dispute.diagnostic().code());
        assertTrue(dispute.getMessage().contains("REALM-DI-003"), dispute.getMessage());
        assertTrue(dispute.getMessage().contains("CycleA -> CycleB -> CycleC -> CycleA"), dispute.getMessage());
    }

    @Test
    void missingBeanFailsFastWithReadableMessage() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(MissingKingdom.class));

        assertEquals(DiagnosticCodes.DI_MISSING_BEAN, dispute.diagnostic().code());
        assertTrue(dispute.getMessage().contains("REALM-DI-001"), dispute.getMessage());
        assertTrue(dispute.getMessage().contains("MissingContract"), dispute.getMessage());
        assertTrue(dispute.getMessage().contains("NeedsMissing"), dispute.getMessage());
    }

    @Test
    void ambiguousBeanFailsFastListingCandidates() {
        RealmDispute dispute = assertThrows(RealmDispute.class,
                () -> Realm.builder().banner(Banner.OFF).establish(AmbiguousKingdom.class));

        RealmDiagnostic diagnostic = dispute.diagnostic();
        assertEquals(DiagnosticCodes.DI_AMBIGUOUS_BEAN, diagnostic.code());
        assertTrue(dispute.getMessage().contains("REALM-DI-002"), dispute.getMessage());
        assertTrue(diagnostic.technical().contains("FirstContractGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("SecondContractGuild"), diagnostic.technical());
        assertTrue(diagnostic.technical().contains("Contract"), diagnostic.technical());
        assertNotNull(diagnostic.remedy());
    }

    @Test
    void beansAreOrderedDeterministically() {
        try (RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(WiringKingdom.class)) {
            List<String> names = ((RealmRuntime) handle).container().beans().stream()
                    .map(bean -> bean.type().getSimpleName())
                    .toList();
            assertEquals(List.of("AlphaGuild", "BetaGuild", "GammaGuild"), names);
        }
    }
}
