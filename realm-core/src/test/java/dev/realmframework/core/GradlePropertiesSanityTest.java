package dev.realmframework.core;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sanity check: the project {@code gradle.properties} must NOT contain a machine-specific JDK
 * path. If it does, a fresh clone on a different machine will fail silently or use a wrong JDK.
 * (The Foojay toolchain resolver in {@code settings.gradle.kts} now provisions JDK 25 on demand.)
 */
class GradlePropertiesSanityTest {

    @Test
    void gradlePropertiesDoesNotContainMachineSpecificJdkPath() throws IOException {
        // Find the project root by walking up from the test class's location.
        Path projectRoot = findProjectRoot();
        assertTrue(projectRoot != null && Files.isDirectory(projectRoot),
                "Could not locate the project root directory");

        Path gradleProperties = projectRoot.resolve("gradle.properties");
        assertTrue(Files.isRegularFile(gradleProperties),
                "gradle.properties not found at " + gradleProperties);

        String content = Files.readString(gradleProperties);

        // Only active property lines matter; comments explaining the rule are allowed to name it.
        String activeProperties = content.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#") && !line.startsWith("!"))
                .collect(Collectors.joining("\n"));

        assertFalse(activeProperties.contains("org.gradle.java.installations.paths"),
                "gradle.properties sets org.gradle.java.installations.paths — "
                        + "a machine-specific JDK path that breaks clone-and-run on other machines. "
                        + "Remove it and place it in ~/.gradle/gradle.properties instead. "
                        + "File contents:\n" + content);
    }

    private static Path findProjectRoot() {
        // The test runs from realm-core/build/classes/java/test; walk up to find the root
        // (the directory that contains both gradle.properties and settings.gradle.kts).
        Path candidate = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        for (int i = 0; i < 8; i++) {
            if (Files.isRegularFile(candidate.resolve("gradle.properties"))
                    && Files.isRegularFile(candidate.resolve("settings.gradle.kts"))) {
                return candidate;
            }
            Path parent = candidate.getParent();
            if (parent == null) break;
            candidate = parent;
        }
        return null;
    }
}
