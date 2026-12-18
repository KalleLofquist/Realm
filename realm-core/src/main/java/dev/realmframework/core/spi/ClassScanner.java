package dev.realmframework.core.spi;

import java.util.List;

/**
 * Finds classes on the classpath. Backed by ClassGraph in M0; replaceable for tests or other
 * environments.
 */
public interface ClassScanner {

    /**
     * Returns every loadable class found in the given package (including subpackages), sorted by
     * name. Framework internals, {@code java.*} and {@code jdk.*} are excluded by implementations.
     */
    List<Class<?>> scan(String basePackage);
}
