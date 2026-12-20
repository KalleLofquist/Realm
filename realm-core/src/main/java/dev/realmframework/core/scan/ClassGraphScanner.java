package dev.realmframework.core.scan;

import dev.realmframework.core.spi.ClassScanner;
import io.github.classgraph.ClassGraph;
import io.github.classgraph.ClassInfo;
import io.github.classgraph.ScanResult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * {@link ClassScanner} backed by ClassGraph. Does not hand-roll bytecode location.
 *
 * <p>Scans the given package and its subpackages. In M0, classes that fail to load are logged
 * to stderr (there is no {@code Diagnostics} reference at scan time) and skipped.
 */
public final class ClassGraphScanner implements ClassScanner {

    private final ClassLoader classLoader;

    public ClassGraphScanner(ClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    @Override
    public List<Class<?>> scan(String basePackage) {
        ClassGraph graph = new ClassGraph()
                .enableClassInfo()
                .enableAnnotationInfo()
                .acceptPackages(basePackage);
        if (classLoader != null) {
            graph.overrideClassLoaders(classLoader);
        }
        List<Class<?>> classes = new ArrayList<>();
        try (ScanResult result = graph.scan()) {
            for (ClassInfo info : result.getAllClasses()) {
                if (info.isAnnotation() || info.isInterface()) {
                    continue;
                }
                try {
                    classes.add(info.loadClass());
                } catch (LinkageError e) {
                    // Unloadable classes (missing optional dependencies) are skipped with a note.
                    // We don't have a Diagnostics reference here, so log to stderr minimally.
                    System.err.println("[REALM] [WARN] Could not load class " + info.getName()
                            + ": " + e.getMessage());
                }
            }
        }
        classes.sort(Comparator.comparing(Class::getName));
        return classes;
    }
}
