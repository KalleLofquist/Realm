package dev.realmframework.core.spi;

import java.util.List;

/**
 * Finds classes on the classpath. Backed by ClassGraph in M0; replaceable for tests or other
 * environments.
 */
public interface ClassScanner {

    /**
     * Returns every loadable concrete class (no interfaces or annotation types) in the given
     * package and its subpackages, sorted by name. Callers pass the user package(s) to scan.
     */
    List<Class<?>> scan(String basePackage);
}
