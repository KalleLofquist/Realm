package dev.realmframework.calamities;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces that realm-calamities depends on realm-core only: it may use any realm-core type
 * (including {@code dev.realmframework.core.calamity}), but must not reach into realm-guilds,
 * realm-court or realm-test.
 */
class ArchitectureBoundaryTest {

    private static final JavaClasses CALAMITIES_CLASSES = new ClassFileImporter()
            .importPackages("dev.realmframework.calamities");

    @Test
    void realmCalamitiesMustNotDependOnRealmGuilds() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.calamities..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.guilds..")
                .allowEmptyShould(true);
        rule.check(CALAMITIES_CLASSES);
    }

    @Test
    void realmCalamitiesMustNotDependOnRealmCourt() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.calamities..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.court..")
                .allowEmptyShould(true);
        rule.check(CALAMITIES_CLASSES);
    }

    @Test
    void realmCalamitiesMustNotDependOnRealmGuard() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.calamities..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.guard..")
                .allowEmptyShould(true);
        rule.check(CALAMITIES_CLASSES);
    }

    @Test
    void realmCalamitiesMustNotDependOnRealmTest() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("dev.realmframework.calamities..")
                .should().dependOnClassesThat()
                .resideInAPackage("dev.realmframework.test..")
                .allowEmptyShould(true);
        rule.check(CALAMITIES_CLASSES);
    }
}
