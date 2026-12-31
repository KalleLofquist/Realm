package dev.realmframework.calamities;

import dev.realmframework.core.RealmDispute;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves that the calamity decision function is deterministic across <em>separate JVM processes</em>,
 * not merely within one. Spawns the real Java 25 launcher with a tiny probe class twice and compares
 * the emitted decision strings, then compares them with an in-process computation.
 */
class CrossProcessDeterminismTest {

    private static final String SIGNATURE =
            "dev.realmframework.fixtures.treasury.TreasuryFixtureGuild#lookup(java.lang.String)";
    private static final int CALLS = 2_000;
    private static final double PROBABILITY = 0.05;

    @Test
    void sameSeedAndSignatureProduceIdenticalDecisionsInSeparateJvms() throws Exception {
        String first = runProbe(42L, SIGNATURE, PROBABILITY, CALLS);
        String second = runProbe(42L, SIGNATURE, PROBABILITY, CALLS);

        assertEquals(first, second, "two separate JVMs with the same seed must agree");
        assertEquals(inProcess(42L, SIGNATURE, PROBABILITY, CALLS), first,
                "the separate JVMs must agree with the current JVM");

        long hits = first.chars().filter(c -> c == '1').count();
        assertTrue(hits > 0, "expected at least one dragon hit over " + CALLS + " calls at 5%");
        assertTrue(hits < CALLS, "expected at least one miss over " + CALLS + " calls at 5%");
    }

    @Test
    void differentSeedsProduceDifferentDecisionsInSeparateJvms() throws Exception {
        String seed42 = runProbe(42L, SIGNATURE, PROBABILITY, CALLS);
        String seed43 = runProbe(43L, SIGNATURE, PROBABILITY, CALLS);
        assertNotEquals(seed42, seed43, "different seeds must not agree across JVMs");
    }

    @Test
    void sameSeedDifferentSignatureProducesDifferentDecisionsInSeparateJvms() throws Exception {
        String lookup = runProbe(42L, SIGNATURE, PROBABILITY, CALLS);
        String transfer = runProbe(42L,
                "dev.realmframework.fixtures.treasury.TreasuryFixtureGuild#transfer(EdgePayload)",
                PROBABILITY, CALLS);
        assertNotEquals(lookup, transfer, "different method signatures must not agree across JVMs");
    }

    private static String inProcess(long seed, String signature, double probability, int count) {
        StringBuilder decisions = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            decisions.append(DragonAttack.fires(seed, signature, i, probability) ? '1' : '0');
        }
        return decisions.toString();
    }

    private static String runProbe(long seed, String signature, double probability, int count)
            throws Exception {
        String javaHome = System.getProperty("java.home");
        String javaExecutable = javaHome + File.separator + "bin" + File.separator
                + (isWindows() ? "java.exe" : "java");
        // realm-calamities lives in its own module: the probe also needs realm-core on its
        // classpath because DragonAttack references core diagnostics types.
        String classpath = codeSource(DeterminismProbe.class) + File.pathSeparator
                + codeSource(DragonAttack.class) + File.pathSeparator
                + codeSource(RealmDispute.class);

        ProcessBuilder builder = new ProcessBuilder(
                javaExecutable,
                "-cp", classpath,
                DeterminismProbe.class.getName(),
                Long.toString(seed), signature, Double.toString(probability), Integer.toString(count));
        builder.redirectErrorStream(true);
        Process process = builder.start();
        byte[] output = process.getInputStream().readAllBytes();
        boolean finished = process.waitFor(60, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
        }
        assertTrue(finished, "determinism probe JVM did not finish in time");
        String text = new String(output, StandardCharsets.UTF_8).trim();
        assertEquals(0, process.exitValue(), "probe JVM failed: " + text);
        return text;
    }

    private static String codeSource(Class<?> type) throws URISyntaxException {
        Path path = Paths.get(type.getProtectionDomain().getCodeSource().getLocation().toURI());
        return path.toString();
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
