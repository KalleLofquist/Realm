package dev.realmframework.core.di;

import dev.realmframework.core.Banner;
import dev.realmframework.core.Realm;
import dev.realmframework.core.RealmHandle;
import dev.realmframework.core.calamity.DragonAttack;
import dev.realmframework.core.calamity.TerminalInterception;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.core.internal.RealmRuntime;
import dev.realmframework.fixtures.minimal.MinimalGuild;
import dev.realmframework.fixtures.minimal.MinimalKingdom;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Container lookup guards: after close, every lookup path throws {@link IllegalStateException}
 * while diagnostics stay readable; direct {@link Container} lookups before
 * {@link Container#initialize()} throw too.
 */
class ContainerGuardTest {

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
    void allLookupsAfterCloseThrowIllegalStateWhileDiagnosticsRemainReadable() {
        RealmHandle handle = Realm.builder().banner(Banner.OFF).establish(MinimalKingdom.class);
        Container container = ((RealmRuntime) handle).container();
        MinimalGuild before = handle.bean(MinimalGuild.class);
        assertSame(before, container.get("minimalGuild"));

        handle.close();

        assertIllegalState(() -> handle.bean(MinimalGuild.class), "handle.bean(Class)");
        assertIllegalState(() -> handle.bean("minimalGuild"), "handle.bean(String)");
        assertIllegalState(() -> container.get(MinimalGuild.class), "container.get(Class)");
        assertIllegalState(() -> container.get("minimalGuild"), "container.get(String)");

        List<?> recorded = handle.diagnostics().recorded();
        assertNotNull(recorded, "diagnostics().recorded() must remain readable after close");
    }

    @Test
    void lookupsBeforeInitializeThrowIllegalStateAndWorkAfterInitialize() {
        Diagnostics diagnostics = new Diagnostics(new Advisor(),
                new PrintStream(OutputStream.nullOutputStream()));
        Container container = new Container(List.of(MinimalGuild.class), diagnostics,
                (beanClass, displayName) -> TerminalInterception.INSTANCE);

        IllegalStateException byType = assertThrows(IllegalStateException.class,
                () -> container.get(MinimalGuild.class));
        assertEquals("Container has not been initialized", byType.getMessage());

        IllegalStateException byName = assertThrows(IllegalStateException.class,
                () -> container.get("minimalGuild"));
        assertEquals("Container has not been initialized", byName.getMessage());

        assertEquals(1, container.definitions().size(), "definitions are inspectable before initialize");

        container.initialize();

        MinimalGuild first = container.get(MinimalGuild.class);
        assertNotNull(first);
        assertSame(first, container.get(MinimalGuild.class), "singleton lookups are cached after initialize");
        assertSame(first, container.get("minimalGuild"));
        assertEquals("pong", first.ping());

        container.close();
        assertIllegalState(() -> container.get(MinimalGuild.class), "container.get(Class) after close");
    }

    private static void assertIllegalState(org.junit.jupiter.api.function.Executable action, String what) {
        IllegalStateException thrown = assertThrows(IllegalStateException.class, action, what);
        assertNotNull(thrown.getMessage(), what + " must carry a message");
    }

    private static void restoreProperty(String key, String saved) {
        if (saved == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, saved);
        }
    }
}
