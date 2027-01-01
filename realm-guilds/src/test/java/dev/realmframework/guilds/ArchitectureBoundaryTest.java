package dev.realmframework.guilds;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces that realm-guilds does not depend on realm-court or realm-test.
 */
class ArchitectureBoundaryTest {

    private static final JavaClasses GUILDS_CLASSES = new ClassFileImporter()
            .importPackages("dev.realmframework.guilds");

    @Test
    void realmGuildsMustNotDependOnRealmCourt() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guilds..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.court..")
                .allowEmptyShould(true);
        rule.check(GUILDS_CLASSES);
    }

    @Test
    void realmGuildsMustNotDependOnRealmGuard() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guilds..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.guard..")
                .allowEmptyShould(true);
        rule.check(GUILDS_CLASSES);
    }

    @Test
    void realmGuildsMustNotDependOnRealmTest() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.guilds..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.test..")
                .allowEmptyShould(true);
        rule.check(GUILDS_CLASSES);
    }
}
