package org.bdinetwork.asr;

import java.util.Set;

import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/// Every REST endpoint of a Core resource whose test lives in this module has a happy and an unhappy path per method
/// (`<method>_...` naming), the convention the association assembly's architecture test applies to the resources whose tests
/// still live there. [#TESTED_IN_CORE] names the resources whose tests have moved; the association assembly's test skips the
/// same names, so each resource is checked exactly once. Move a resource's name here when its test moves.
@AnalyzeClasses(packages = "org.bdinetwork.asr")
class RestEndpointTestCoverageTest {

    static final Set<String> TESTED_IN_CORE = Set.of("AuditRecordResource", "BackgroundTaskResource",
            "OnboardingSettingsResource", "ParticipantInfoResource", "ParticipantResource",
            "SystemResource");

    @ArchTest
    static void every_core_rest_endpoint_must_have_happy_and_unhappy_path_tests(JavaClasses classes) {
        methods().that().areAnnotatedWith(GET.class).or().areAnnotatedWith(POST.class).or()
                .areAnnotatedWith(PUT.class).or().areAnnotatedWith(DELETE.class).or().areAnnotatedWith(PATCH.class)
                .and().areDeclaredInClassesThat().areNotInterfaces().and().areDeclaredInClassesThat()
                .areNotAnnotatedWith(RegisterRestClient.class).and().areNotAnnotatedWith(PermitAll.class)
                .should(new ArchCondition<JavaMethod>("have happy and unhappy path tests") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        JavaClass resourceClass = method.getOwner();
                        if (!TESTED_IN_CORE.contains(resourceClass.getSimpleName())) {
                            return;
                        }
                        String testClassName = resourceClass.getSimpleName() + "Test";
                        JavaClass testClass = null;
                        for (JavaClass candidate : classes) {
                            if (candidate.getSimpleName().equals(testClassName)) {
                                testClass = candidate;
                                break;
                            }
                        }
                        if (testClass == null) {
                            events.add(SimpleConditionEvent.violated(method,
                                    String.format("Resource class %s has no corresponding test class ending in %s",
                                            resourceClass.getName(), testClassName)));
                            return;
                        }

                        String prefix = method.getName() + "_";
                        var testMethodNames = testClass.getMethods().stream().map(JavaMethod::getName)
                                .filter(name -> name.startsWith(prefix)).toList();
                        boolean hasHappy = testMethodNames.stream()
                                .anyMatch(name -> name.contains("allow") || name.contains("happy")
                                        || name.contains("success") || name.contains("200") || name.contains("201")
                                        || name.contains("202") || name.contains("204") || name.contains("ok"));
                        boolean hasUnhappy = testMethodNames.stream()
                                .anyMatch(name -> name.contains("deny") || name.contains("forbidden")
                                        || name.contains("unauthorized") || name.contains("401")
                                        || name.contains("403") || name.contains("fail"));
                        if (!hasHappy || !hasUnhappy) {
                            events.add(SimpleConditionEvent.violated(method,
                                    String.format("Method %s in %s is missing %s tests (convention: %s_...)",
                                            method.getName(), resourceClass.getSimpleName(),
                                            !hasHappy && !hasUnhappy ? "happy and unhappy path"
                                                    : !hasHappy ? "happy path" : "unhappy path",
                                            method.getName())));
                        }
                    }
                }).check(classes);
    }
}
