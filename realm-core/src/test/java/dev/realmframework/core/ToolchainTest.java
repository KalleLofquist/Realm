package dev.realmframework.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Verifies the toolchain rather than the framework: the produced bytecode really is Java 25
 * (class file major version 69) and the tests execute on the Java 25 toolchain JVM, not on the
 * JDK 24 that {@code JAVA_HOME} points at.
 */
class ToolchainTest {

    private static final int JAVA_25_MAJOR_VERSION = 69;

    @Test
    void compiledBytecodeTargetsJava25() throws Exception {
        assertEquals(JAVA_25_MAJOR_VERSION, majorVersion(Realm.class),
                "Realm.class must be class file version 69 (Java 25)");
        assertEquals(JAVA_25_MAJOR_VERSION, majorVersion(ToolchainTest.class),
                "test classes must be class file version 69 (Java 25)");
    }

    @Test
    void testsExecuteOnTheJava25Toolchain() {
        assertEquals(25, Runtime.version().feature(),
                "tests must run on the Java 25 toolchain, not JAVA_HOME's JDK 24; actual: "
                        + Runtime.version() + " from " + System.getProperty("java.home"));
    }

    private static int majorVersion(Class<?> type) throws IOException {
        String resource = type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "missing class resource " + resource);
            byte[] header = in.readNBytes(8);
            assertEquals(8, header.length, "truncated class file " + resource);
            int magic = ((header[0] & 0xFF) << 24) | ((header[1] & 0xFF) << 16)
                    | ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
            assertEquals(0xCAFEBABE, magic, "not a class file: " + resource);
            return ((header[6] & 0xFF) << 8) | (header[7] & 0xFF);
        }
    }
}
