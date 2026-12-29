package dev.realmframework.core.di;

import dev.realmframework.core.calamity.TerminalInterception;
import dev.realmframework.core.diagnostics.Advisor;
import dev.realmframework.core.diagnostics.Diagnostics;
import dev.realmframework.fixtures.m1provided.CourtHeraldGuild;
import dev.realmframework.fixtures.m1provided.Herald;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rules for framework-provided beans in {@link Container}: exact-type matching only (no supertype
 * or interface matching), provided beans win over Guild candidates for their exact type, they are
 * excluded from {@code definitions()}/{@code beanTypes()}/{@code beans()}, and the four-argument
 * constructor validates its provided-bean map fail-fast.
 */
class ContainerProvidedBeanTest {

    @Test
    void providedBeanWinsForExactTypeButNeverMatchesItsInterface() {
        CourtHeraldGuild provided = new CourtHeraldGuild();
        provided.rename("provided");

        Container container = newContainer(Map.of(CourtHeraldGuild.class, provided));
        try {
            container.initialize();

            assertSame(provided, container.get(CourtHeraldGuild.class),
                    "a provided bean wins over the Guild candidate for its exact type");
            assertSame(provided, container.get(CourtHeraldGuild.class));
            assertEquals("provided", container.get(CourtHeraldGuild.class).name());

            Herald viaInterface = container.get(Herald.class);
            assertNotNull(viaInterface);
            assertEquals(CourtHeraldGuild.class, viaInterface.getClass());
            assertNotSame(provided, viaInterface,
                    "provided beans match exact requested types only, never an interface");
            assertEquals("guild", viaInterface.name(),
                    "the interface lookup resolves the Guild-created instance");
            assertSame(viaInterface, container.get(Herald.class),
                    "the Guild singleton resolved via the interface is cached");
            assertEquals("provided", provided.name(), "the provided instance is untouched");
        } finally {
            container.close();
        }
    }

    @Test
    void providedBeanKeyedByInterfaceDoesNotShadowTheImplementingGuild() {
        Herald provided = () -> "provided-herald";

        Container container = newContainer(Map.of(Herald.class, provided));
        try {
            container.initialize();

            assertSame(provided, container.get(Herald.class),
                    "an exact interface key matches a request for that interface");

            CourtHeraldGuild guild = container.get(CourtHeraldGuild.class);
            assertNotNull(guild);
            assertEquals("guild", guild.name(),
                    "a provided interface bean does not shadow the Guild implementation class");
            assertEquals("provided-herald", provided.name());
        } finally {
            container.close();
        }
    }

    @Test
    void providedBeansAreExcludedFromDefinitionsBeanTypesAndBeans() {
        StringBuilder providedExtra = new StringBuilder("provided");
        CourtHeraldGuild providedGuild = new CourtHeraldGuild();
        providedGuild.rename("provided");

        Map<Class<?>, Object> providedBeans = new HashMap<>();
        providedBeans.put(StringBuilder.class, providedExtra);
        providedBeans.put(CourtHeraldGuild.class, providedGuild);

        Container container = newContainer(providedBeans);
        try {
            container.initialize();

            assertSame(providedExtra, container.get(StringBuilder.class));
            assertSame(providedGuild, container.get(CourtHeraldGuild.class));

            assertEquals(List.of(CourtHeraldGuild.class), container.beanTypes(),
                    "provided bean types are not scanned bean types");
            assertEquals(List.of(CourtHeraldGuild.class),
                    container.definitions().stream().map(Container.Definition::type).toList(),
                    "provided beans are not definitions");
            assertEquals(List.of(CourtHeraldGuild.class),
                    container.beans().stream().map(Container.Bean::type).toList(),
                    "provided beans are not added to beans()");

            assertTrue(container.beanTypes().stream().noneMatch(type -> type == StringBuilder.class));
            assertTrue(container.definitions().stream()
                    .noneMatch(definition -> definition.type() == StringBuilder.class));
            assertTrue(container.beans().stream().noneMatch(bean -> bean.type() == StringBuilder.class));

            assertNotSame(providedGuild, container.beans().iterator().next().instance(),
                    "beans() holds the Guild-created singleton, not the provided instance");
        } finally {
            container.close();
        }
    }

    @Test
    void providedBeanMapIsCopiedDefensively() {
        StringBuilder provided = new StringBuilder("provided");
        Map<Class<?>, Object> providedBeans = new HashMap<>();
        providedBeans.put(StringBuilder.class, provided);

        Container container = newContainer(providedBeans);
        providedBeans.clear();
        providedBeans.put(StringBuilder.class, new StringBuilder("mutated"));

        try {
            container.initialize();
            assertSame(provided, container.get(StringBuilder.class),
                    "mutating the caller's map after construction must not affect the container");
        } finally {
            container.close();
        }
    }

    @Test
    void constructorValidatesProvidedBeansFailFast() {
        assertThrows(NullPointerException.class, () -> newContainer(null),
                "a null provided-bean map is rejected");

        Map<Class<?>, Object> nullKey = new HashMap<>();
        nullKey.put(null, "value");
        assertThrows(NullPointerException.class, () -> newContainer(nullKey),
                "a null provided-bean key is rejected");

        Map<Class<?>, Object> nullValue = new HashMap<>();
        nullValue.put(Herald.class, null);
        assertThrows(NullPointerException.class, () -> newContainer(nullValue),
                "a null provided-bean value is rejected");

        Map<Class<?>, Object> wrongType = new HashMap<>();
        wrongType.put(Herald.class, "not a herald");
        IllegalArgumentException mismatch = assertThrows(IllegalArgumentException.class,
                () -> newContainer(wrongType),
                "a provided bean that is not an instance of its key type is rejected");
        assertTrue(mismatch.getMessage().contains(Herald.class.getName()),
                mismatch.getMessage());
    }

    // ---------------------------------------------------------------- helpers

    private static Container newContainer(Map<Class<?>, Object> providedBeans) {
        Diagnostics diagnostics = new Diagnostics(new Advisor(),
                new PrintStream(OutputStream.nullOutputStream()));
        return new Container(List.of(CourtHeraldGuild.class), diagnostics,
                (beanClass, displayName) -> TerminalInterception.INSTANCE, providedBeans);
    }
}
