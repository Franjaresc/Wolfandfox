package dev.franjaresc.wolfandfox;

import static com.tngtech.archunit.base.DescribedPredicate.alwaysTrue;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inner layers use allow-lists, so a new framework dependency fails by default. ArchUnit also fails
 * a rule that matches no classes, so a renamed package can't silently disable it.
 */
@AnalyzeClasses(packages = "dev.franjaresc.wolfandfox", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    // These patterns match the same layer in every module, such as route and pricing.
    private static final String DOMAIN = "..domain..";
    private static final String APPLICATION = "..application..";
    private static final String PORTS = "..application.port..";
    private static final String INPUT_PORTS = "..application.port.in..";
    private static final String OUTPUT_PORTS = "..application.port.out..";
    private static final String SERVICES = "..application.service..";
    private static final String WEB_ADAPTER = "..adapter.in.web..";
    private static final String OUTPUT_ADAPTERS = "..adapter.out..";
    private static final String PERSISTENCE_ADAPTER = "..adapter.out.persistence..";

    // Shared code that belongs to no module.
    private static final String GENERATED_API = "dev.franjaresc.wolfandfox.api.generated..";
    private static final String SHARED = "dev.franjaresc.wolfandfox.common..";
    private static final String SHARED_WEB = "dev.franjaresc.wolfandfox.common.web..";

    /** Each top-level package is a module, apart from the shared ones. */
    private static final String MODULES = "dev.franjaresc.wolfandfox.(*)..";

    @ArchTest
    static final ArchRule domainDependsOnlyOnItselfAndTheJdk = classes()
            .that().resideInAPackage(DOMAIN)
            .should().onlyDependOnClassesThat().resideInAnyPackage(DOMAIN, "java..");

    @ArchTest
    static final ArchRule portsDependOnlyOnTheApplicationDomainAndTheJdk = classes()
            .that().resideInAPackage(PORTS)
            .should().onlyDependOnClassesThat().resideInAnyPackage(APPLICATION, DOMAIN, "java..");

    /**
     * The one framework exception, limited to services and to this annotation. Propagation and
     * Isolation are listed because they are the types of its default attribute values, which ArchUnit
     * reports as dependencies of every annotated method.
     */
    @ArchTest
    static final ArchRule servicesMayAddOnlySpringTransactional = classes()
            .that().resideInAPackage(SERVICES)
            .should().onlyDependOnClassesThat(resideInAnyPackage(APPLICATION, DOMAIN, "java..")
                    .or(equivalentTo(Transactional.class))
                    .or(equivalentTo(Propagation.class))
                    .or(equivalentTo(Isolation.class)));

    /**
     * Business rules such as "no closures in the future" depend on today's date, so the domain and use
     * cases must get time from the injected Clock. Calls such as LocalDate.now(clock) stay allowed.
     */
    @ArchTest
    static final ArchRule domainAndApplicationNeverReadTheSystemClock = noClasses()
            .that().resideInAnyPackage(DOMAIN, APPLICATION)
            .should().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .orShould().callMethod(Instant.class, "now")
            .orShould().callMethod(ZonedDateTime.class, "now")
            .orShould().callMethod(OffsetDateTime.class, "now")
            .orShould().callMethod(Clock.class, "systemUTC")
            .orShould().callMethod(Clock.class, "systemDefaultZone");

    @ArchTest
    static final ArchRule adaptersDoNotDependOnEachOther = slices()
            .matching("dev.franjaresc.wolfandfox.(*).adapter.(*).(*)..")
            .should().notDependOnEachOther();

    /**
     * Modules meet only through input ports, such as the route module asking pricing for prices.
     * Any other reach into another module, including its domain types, fails. Shared code is exempt.
     */
    @ArchTest
    static final ArchRule modulesMeetOnlyThroughInputPorts = slices()
            .matching(MODULES)
            .should().notDependOnEachOther()
            .ignoreDependency(alwaysTrue(), resideInAnyPackage(INPUT_PORTS, SHARED, GENERATED_API));

    /** Shared code knows nothing of any module, so it can't tie them together. */
    @ArchTest
    static final ArchRule sharedCodeDependsOnNoModule = classes()
            .that().resideInAPackage(SHARED)
            .should().onlyDependOnClassesThat().resideInAnyPackage(
                    SHARED,
                    GENERATED_API,
                    "java..",
                    "jakarta..",
                    "org.springframework..",
                    "org.slf4j..",
                    "tools.jackson..");

    @ArchTest
    static final ArchRule jpaEntitiesLiveInThePersistenceAdapter = classes()
            .that().areAnnotatedWith(Entity.class)
            .should().resideInAPackage(PERSISTENCE_ADAPTER);

    @ArchTest
    static final ArchRule jpaEntitiesNeverLeaveThePersistenceAdapter = noClasses()
            .that().resideOutsideOfPackage(PERSISTENCE_ADAPTER)
            .should().dependOnClassesThat().areAnnotatedWith(Entity.class);

    @ArchTest
    static final ArchRule controllersReachDataOnlyThroughInputPorts = noClasses()
            .that().resideInAPackage(WEB_ADAPTER)
            .should().dependOnClassesThat().resideInAnyPackage(
                    OUTPUT_ADAPTERS, OUTPUT_PORTS, SERVICES, "org.springframework.data..", "jakarta.persistence..");

    /**
     * The generated code lives in a shared package, so every module's web adapter can use it. The
     * shared problem handling also uses its problem codes.
     */
    @ArchTest
    static final ArchRule generatedApiCodeStaysInTheWebAdapter = noClasses()
            .that().resideOutsideOfPackages(WEB_ADAPTER, GENERATED_API, SHARED_WEB)
            .should().dependOnClassesThat().resideInAPackage(GENERATED_API);
}
