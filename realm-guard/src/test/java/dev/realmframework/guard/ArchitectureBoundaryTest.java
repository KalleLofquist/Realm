package dev.realmframework.guard;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces that realm-guard depends on realm-core only: it must not reach into the HTTP
 * transport, routing, internal runtime, bootstrap {@code Realm}, or the other sibling modules.
 */
class ArchitectureBoundaryTest {

    private static final JavaClasses GUARD_CLASSES = new ClassFileImporter()
            .importPackages("dev.realmframework.guard");

    @Test
    void realmGuardMustNotDependOnRealmHttpLayer() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guard..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "dev.realmframework.core.http..",
                        "dev.realmframework.core.internal..",
                        "dev.realmframework.core.spi..")
                .allowEmptyShould(true);
        rule.check(GUARD_CLASSES);
    }

    @Test
    void realmGuardMustNotDependOnRealmBootstrap() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guard..")
                .should().dependOnClassesThat()
                .haveFullyQualifiedName("dev.realmframework.core.Realm")
                .allowEmptyShould(true);
        rule.check(GUARD_CLASSES);
    }

    @Test
    void realmGuardMustNotDependOnSiblingModules() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guard..")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "dev.realmframework.guilds..",
                        "dev.realmframework.calamities..",
                        "dev.realmframework.test..")
                .allowEmptyShould(true);
        rule.check(GUARD_CLASSES);
    }
}
