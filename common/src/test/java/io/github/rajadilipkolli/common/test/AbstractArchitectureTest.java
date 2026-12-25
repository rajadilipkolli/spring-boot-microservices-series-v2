/*** Licensed under MIT License Copyright (c) 2026 Raja Kolli. ***/
package io.github.rajadilipkolli.common.test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.enofex.taikai.Taikai;
import com.enofex.taikai.java.ImportsConfigurer;
import com.enofex.taikai.spring.RepositoriesConfigurer;
import com.enofex.taikai.spring.ServicesConfigurer;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;

/**
 * Shared ArchUnit and Taikai architectural fitness functions reusable across all service modules.
 * Subclasses only need to return their root package from {@link #rootPackage()}.
 */
public abstract class AbstractArchitectureTest {

    protected abstract String rootPackage();

    protected JavaClasses importClasses() {
        return new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(rootPackage());
    }

    @Test
    void shouldFulfillTaikaiArchitectureConstraints() {
        Taikai.builder()
                .namespace(rootPackage())
                .java(
                        java ->
                                java.noUsageOfDeprecatedAPIs()
                                        .utilityClassesShouldBeFinalAndHavePrivateConstructor()
                                        .imports(ImportsConfigurer::shouldHaveNoCycles))
                .spring(
                        spring ->
                                spring.noAutowiredFields()
                                        .controllers(
                                                controllers ->
                                                        controllers
                                                                .namesShouldEndWithController()
                                                                .shouldBeAnnotatedWithRestController())
                                        .services(ServicesConfigurer::namesShouldEndWithService)
                                        .repositories(
                                                RepositoriesConfigurer
                                                        ::namesShouldEndWithRepository))
                .build()
                .checkAll();
    }

    @Test
    void domainShouldNotDependOnWebOrPersistenceAdapters() {
        ArchRule rule =
                noClasses()
                        .that()
                        .resideInAnyPackage("..entities..", "..model..", "..domain..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(
                                "..web..",
                                "..controllers..",
                                "..repositories..",
                                "org.springframework.web..",
                                "org.jooq..");
        rule.allowEmptyShould(true).check(importClasses());
    }

    @Test
    void servicesShouldNotDependOnWebLayer() {
        ArchRule rule =
                noClasses()
                        .that()
                        .resideInAPackage("..services..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage("..web..", "..controllers..");
        rule.allowEmptyShould(true).check(importClasses());
    }

    @Test
    void controllersShouldNotReturnEntitiesOrJooqRecords() {
        ArchRule rule =
                methods()
                        .that()
                        .arePublic()
                        .and()
                        .areDeclaredInClassesThat()
                        .resideInAnyPackage("..web.controllers..", "..controllers..")
                        .should(notReturnEntityOrJooqRecord());
        rule.allowEmptyShould(true).check(importClasses());
    }

    @Test
    void productionCodeShouldUseClockInsteadOfSystemCurrentTimeMillis() {
        ArchRule rule =
                noClasses()
                        .that()
                        .resideInAnyPackage(
                                "..services..", "..web..", "..controllers..", "..repositories..")
                        .should()
                        .callMethod(System.class, "currentTimeMillis");
        rule.allowEmptyShould(true).check(importClasses());
    }

    @Test
    void publicServiceMethodsShouldHaveJSpecifyNullabilityOrNullMarkedPackage() {
        DescribedPredicate<JavaMethod> isPublicServiceMethod =
                new DescribedPredicate<>("public method in ..services..") {
                    @Override
                    public boolean test(JavaMethod method) {
                        JavaClass owner = method.getOwner();
                        return owner.getPackageName().contains(".services")
                                && owner.getModifiers().contains(JavaModifier.PUBLIC)
                                && method.getModifiers().contains(JavaModifier.PUBLIC)
                                && !method.getModifiers().contains(JavaModifier.SYNTHETIC);
                    }
                };
        ArchRule rule =
                methods()
                        .that(isPublicServiceMethod)
                        .should(
                                new ArchCondition<>(
                                        "declare JSpecify @Nullable/@NonNull or belong to a @NullMarked package") {
                                    @Override
                                    public void check(JavaMethod method, ConditionEvents events) {
                                        boolean packageNullMarked =
                                                method.getOwner()
                                                        .getPackage()
                                                        .isAnnotatedWith(
                                                                "org.jspecify.annotations.NullMarked");
                                        if (packageNullMarked) {
                                            return;
                                        }
                                        boolean hasReturnAnnotation =
                                                method.getRawReturnType().isPrimitive()
                                                        || "void"
                                                                .equals(
                                                                        method.getRawReturnType()
                                                                                .getName())
                                                        || method.isAnnotatedWith(
                                                                "org.jspecify.annotations.Nullable")
                                                        || method.isAnnotatedWith(
                                                                "org.jspecify.annotations.NonNull");
                                        if (!hasReturnAnnotation) {
                                            events.add(
                                                    SimpleConditionEvent.violated(
                                                            method,
                                                            method.getFullName()
                                                                    + " is missing JSpecify nullability annotation or @NullMarked package"));
                                        }
                                    }
                                });
        rule.allowEmptyShould(true).check(importClasses());
    }

    private static ArchCondition<JavaMethod> notReturnEntityOrJooqRecord() {
        return new ArchCondition<>("not return JPA entities, domain entities, or jOOQ records") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                JavaClass returnType = method.getRawReturnType();
                String pkg = returnType.getPackageName();
                boolean isEntity =
                        returnType.isAnnotatedWith("jakarta.persistence.Entity")
                                || pkg.contains(".entities")
                                || returnType.isAssignableTo("org.jooq.TableRecord")
                                || returnType.isAssignableTo("org.jooq.Record");
                if (isEntity) {
                    events.add(
                            SimpleConditionEvent.violated(
                                    method,
                                    method.getFullName()
                                            + " returns entity/record type "
                                            + returnType.getName()));
                }
            }
        };
    }
}
