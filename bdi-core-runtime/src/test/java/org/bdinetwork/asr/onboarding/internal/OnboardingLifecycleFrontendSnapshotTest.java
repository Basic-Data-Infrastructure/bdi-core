package org.bdinetwork.asr.onboarding.internal;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.testsupport.ModuleFiles;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import static org.assertj.core.api.Assertions.assertThat;

/// COMP-775: pins the provenance of the frontend's derived lifecycle edge table. The portals no longer hand-transcribe
/// which verbs are legal from which status (the drift that let Archive be offered on a state the backend refused with
/// 409); they read the committed snapshot below instead. This test is the other half of that contract: it derives the
/// same table straight from [OnboardingLifecycle] and fails the build the moment the two disagree, mirroring
/// `OpenApiContractSnapshotTest`'s pattern for the OpenAPI spec.
///
/// @apiNote A plain unit test, not `@QuarkusTest`: [OnboardingLifecycle] is pure `(from, action) -> to` data with no
///          JPA, CDI or I/O, so nothing here needs the container.
class OnboardingLifecycleFrontendSnapshotTest {

    /// The frontend's committed derived table, read from its sibling module and never written here — the same direction
    /// `OpenApiContractSnapshotTest` enforces for the OpenAPI spec.
    private static final Path COMMITTED = ModuleFiles
            .at("../portal-shared/src/data/generated/onboardingLifecycleEdges.json");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void committedSnapshot_matchesOnboardingLifecycleEdges() {
        assertThat(COMMITTED).as("the frontend's committed lifecycle edge snapshot").exists();

        JsonNode committed = read(COMMITTED);
        JsonNode derived = derivedEdges();

        assertThat(committed).as("""
                portal-shared/src/data/generated/onboardingLifecycleEdges.json has drifted from \
                OnboardingLifecycle's actual (from, action) -> to edges. Regenerate it from the topology below \
                instead of editing it by hand.""").isEqualTo(derived);
    }

    /// Walks every `(Status, OnboardingLifecycleAction)` pair in enum declaration order and keeps the legal edges,
    /// exactly the iteration order the committed snapshot was written in — so a straight `JsonNode#equals` is a valid
    /// comparison and not just a same-elements check.
    private static JsonNode derivedEdges() {
        ArrayNode edges = MAPPER.createArrayNode();
        for (Status from : Status.values()) {
            for (OnboardingLifecycleAction action : OnboardingLifecycleAction.values()) {
                OnboardingLifecycle.transition(from, action).ifPresent(to -> {
                    var edge = MAPPER.createObjectNode();
                    edge.put("from", from.name());
                    edge.put("action", action.name());
                    edge.put("to", to.name());
                    edges.add(edge);
                });
            }
        }
        return edges;
    }

    private static JsonNode read(Path file) {
        try {
            return MAPPER.readTree(Files.readString(file));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the committed lifecycle edge snapshot at "
                    + file.toAbsolutePath(), e);
        }
    }
}
