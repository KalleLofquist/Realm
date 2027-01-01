package dev.realmframework.core;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces module dependency boundaries as described in AGENTS.md.
 * Fails fast if realm-core code ever imports realm-calamities, realm-court, realm-guilds or
 * realm-test types.
 */
class ArchitectureBoundaryTest {

    private static final JavaClasses CORE_CLASSES = new ClassFileImporter()
            .importPackages("dev.realmframework.core");

    @Test
    void realmCoreMustNotDependOnRealmCalamities() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.core..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.calamities..")
                .allowEmptyShould(true);
        rule.check(CORE_CLASSES);
    }

    @Test
    void realmCoreMustNotDependOnRealmCourt() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.core..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.court..")
                .allowEmptyShould(true);
        rule.check(CORE_CLASSES);
    }

    @Test
    void realmCoreMustNotDependOnRealmGuilds() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.core..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.guilds..")
                .allowEmptyShould(true);
        rule.check(CORE_CLASSES);
    }

    @Test
    void realmCoreMustNotDependOnRealmGuard() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.core..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.guard..")
                .allowEmptyShould(true);
        rule.check(CORE_CLASSES);
    }

    @Test
    void realmCoreMustNotDependOnRealmTest() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.core..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.test..")
                .allowEmptyShould(true);
        rule.check(CORE_CLASSES);
    }
}
