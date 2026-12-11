package org.bdinetwork.asr.onboarding.rest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/// Plain-JUnit (no Quarkus, no database) guard that the core's country-dispatching onboarding resources describe the
/// *shape* they serve and never one country's vocabulary. The country wizards in an association application own their own field names
/// and labels; a core endpoint that documents them has to be edited whenever a wizard changes, and its published
/// contract then advertises German knowledge to every reader (COMP-866).
///
/// @implNote A source scan rather than an ArchUnit rule on purpose: what leaked here was prose inside `@Operation` and
///           `@ExampleObject` annotation values, and ArchUnit reads bytecode, where an annotation's string literal is
///           not a dependency it can constrain. The denylist is deliberately short — these are the words that actually
///           leaked — and it is cheaper to extend than to justify.
///           <p>
///           The scan covers `org/bdinetwork/asr/onboarding/rest/` only, so it is a guard on the *published contract*,
///           not on core as a whole. One country-specific literal is known to survive elsewhere in core and is left
///           alone deliberately: `org.bdinetwork.asr.error.ViolationMessages.REGISTER_COURT_NOT_BLANK`, whose message
///           key resolves to a `Registergericht` phrase in `ValidationMessages.properties`. That residue is a
///           validation-message catalogue shared by the DE wizard's DTOs, not endpoint documentation, so widening the
///           scan to it would only force the denylist to grow while the shared catalogue keeps its own migration
///           question open. Recorded on COMP-866 rather than left unstated (AC4).
class CoreOnboardingRestIsCountryNeutralTest {

    /// The core package whose resources must stay country-neutral, anchored on the module directory rather than on the
    /// working directory, so the scan finds its sources from an IDE run and a repository-root build alike.
    private static final Path CORE_REST_SOURCES = ModuleFiles
            .at("../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/rest");

    /// Words that belong to one country's register vocabulary, not to a country-dispatching core endpoint.
    private static final List<String> COUNTRY_SPECIFIC_WORDS = List.of("Amtsgericht", "Registergericht",
            "registerCourt");

    @Test
    @DisplayName("no core onboarding resource names a single country's register vocabulary")
    void coreOnboardingRestSources_carryNoCountrySpecificLiteral() {
        assertThat(javaSourcesUnder(CORE_REST_SOURCES)).isNotEmpty().allSatisfy(source -> assertThat(readString(source))
                .as("%s must describe the shape it serves, not one country's field names", source)
                .doesNotContain(COUNTRY_SPECIFIC_WORDS));
    }

    private static List<Path> javaSourcesUnder(Path root) {
        assertThat(root).as("the scanned package must exist").isDirectory();
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(path -> path.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot walk " + root, e);
        }
    }

    private static String readString(Path source) {
        try {
            return Files.readString(source);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + source, e);
        }
    }
}
