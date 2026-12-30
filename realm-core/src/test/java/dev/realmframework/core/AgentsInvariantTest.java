package dev.realmframework.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Automated checks for AGENTS.md invariants that are hard to enforce by convention alone.
 */
class AgentsInvariantTest {

    // Resolve repo root relative to the working directory (always the repo root in Gradle).
    private static final Path REPO_ROOT = Paths.get("").toAbsolutePath();

    /**
     * No test source file may contain @{@code Disabled}. Fix the behaviour or the test instead.
     */
    @Test
    void noDisabledAnnotationsInTestSources() throws IOException {
        final String disabledAnnotation = "@" + "Disabled";
        List<Path> violations;
        try (Stream<Path> walk = Files.walk(REPO_ROOT)) {
            violations = walk
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> p.toString().contains(java.io.File.separator + "test" + java.io.File.separator))
                    .filter(p -> {
                        try {
                            return Files.readString(p).contains(disabledAnnotation);
                        } catch (IOException e) {
                            return false;
                        }
                    })
                    .toList();
        }
        if (!violations.isEmpty()) {
            fail(disabledAnnotation + " found in test source(s) — fix the behaviour or the test:\n"
                    + violations.stream()
                            .map(p -> "  " + REPO_ROOT.relativize(p))
                            .reduce("", (a, b) -> a + "\n" + b));
        }
    }

    /**
     * No production source file may contain machine-specific Gradle paths.
     * (Extends GradlePropertiesSanityTest to cover all source files.)
     */
    @Test
    void noMachineSpecificPathsInSources() throws IOException {
        List<Path> violations;
        try (Stream<Path> walk = Files.walk(REPO_ROOT)) {
            violations = walk
                    .filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".kts")
                            || p.toString().endsWith(".toml"))
                    .filter(p -> !p.toString().contains(java.io.File.separator + ".gradle" + java.io.File.separator))
                    .filter(p -> !p.toString().contains(java.io.File.separator + "build" + java.io.File.separator))
                    // Only check production sources, not test sources (test sources may reference the
                    // string as the subject of an assertion, like GradlePropertiesSanityTest does).
                    .filter(p -> !p.toString().contains(java.io.File.separator + "test" + java.io.File.separator))
                    .filter(p -> {
                        try {
                            String content = Files.readString(p);
                            // Look for org.gradle.java.installations.paths in source
                            // Split to avoid self-match in this test file
                            return content.contains("org.gradle.java.installations" + ".paths");
                        } catch (IOException e) {
                            return false;
                        }
                    })
                    .toList();
        }
        if (!violations.isEmpty()) {
            fail("Machine-specific Gradle path found in source(s) — keep it in ~/.gradle/gradle.properties:\n"
                    + violations.stream()
                            .map(p -> "  " + REPO_ROOT.relativize(p))
                            .reduce("", (a, b) -> a + "\n" + b));
        }
    }

    /**
     * Every @Kingdom test fixture must be in its own isolated package — no two @Kingdom
     * classes may share the same package prefix, since ClassGraph scans subpackages and
     * one scan can accidentally pick up another fixture's @Guild beans.
     *
     * Concretely: for every pair of @Kingdom fixture classes, neither package should be a
     * prefix of the other.
     */
    @Test
    void noTestKingdomPackageCollisions() throws IOException {
        // Collect all @Kingdom-annotated classes in test source trees.
        List<String> kingdomPackages;
        try (Stream<Path> walk = Files.walk(REPO_ROOT)) {
            kingdomPackages = walk
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> p.toString().contains(java.io.File.separator + "test" + java.io.File.separator))
                    .filter(p -> {
                        try {
                            String content = Files.readString(p);
                            return content.contains("@Kingdom") && content.contains("class ");
                        } catch (IOException e) {
                            return false;
                        }
                    })
                    .map(p -> {
                        // Extract package from "package dev.realmframework.xxx.yyy;" line.
                        try {
                            return Files.readString(p).lines()
                                    .filter(line -> line.startsWith("package "))
                                    .findFirst()
                                    .map(line -> line.replace("package ", "").replace(";", "").trim())
                                    .orElse("");
                        } catch (IOException e) {
                            return "";
                        }
                    })
                    .filter(pkg -> !pkg.isEmpty())
                    .distinct()
                    .sorted()
                    .toList();
        }

        List<String> collisions = new java.util.ArrayList<>();
        for (int i = 0; i < kingdomPackages.size(); i++) {
            for (int j = i + 1; j < kingdomPackages.size(); j++) {
                String a = kingdomPackages.get(i);
                String b = kingdomPackages.get(j);
                // a is a prefix of b (or equal) → collision
                if (b.startsWith(a + ".") || a.equals(b)) {
                    collisions.add("  '" + a + "' is a prefix of '" + b + "'");
                }
                // b is a prefix of a → collision
                if (a.startsWith(b + ".")) {
                    collisions.add("  '" + b + "' is a prefix of '" + a + "'");
                }
            }
        }
        if (!collisions.isEmpty()) {
            fail("@Kingdom fixture package collisions detected — each @Kingdom must be in its own isolated package:\n"
                    + String.join("\n", collisions));
        }
    }
}
