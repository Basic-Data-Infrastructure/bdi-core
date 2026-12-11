package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import jakarta.inject.Inject;

import org.bdinetwork.asr.onboarding.EnrichmentRuns;
import org.bdinetwork.asr.onboarding.EnrichmentRuns.RunStatus;
import org.bdinetwork.asr.onboarding.EnrichmentRuns.StepReport;
import org.bdinetwork.asr.onboarding.EnrichmentRuns.StepStatus;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.internal.persistence.EnrichmentRunRecordRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// The [EnrichmentRuns] seam over a real `enrichment_run` row: a persisted record reads back as the latest run with its
/// status and every step's own outcome, including a timed-out step by name.
@QuarkusTest
@Tag("requires-database")
class EnrichmentRunsImplDbTest {

    @Inject
    EnrichmentRuns enrichmentRuns;

    @Inject
    EnrichmentRunRecordRepository runRecords;

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    ObjectMapper objectMapper;

    @Test
    void latestFor_persistedConflictRun_readsStatusAndStepOutcomes() throws Exception {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        var outcomes = List.of(
                EnricherOutcome.ok("NlSubmissionEnricher",
                        List.of(new StepOutcome("NlEuidEnricher", EnricherOutcome.Outcome.OK, null))),
                EnricherOutcome.failed("NlReviewEnricher", "register unavailable", "NlKvkEnricher",
                        List.of(new StepOutcome("NlKvkEnricher", EnricherOutcome.Outcome.FAILED,
                                "register unavailable"),
                                new StepOutcome("ViesEnricher", EnricherOutcome.Outcome.TIMED_OUT, null))));
        var record = new EnrichmentRunRecord();
        record.requestId = request.id;
        record.trigger = EnrichmentRunRecord.TriggerKind.MANUAL;
        record.status = EnrichmentRunRecord.Status.CONFLICT;
        record.failureReason = "guard conflict in step NlEuidEnricher of NlSubmissionEnricher ended the run";
        record.enricherOutcomes = objectMapper.writeValueAsString(outcomes);
        QuarkusTransaction.requiringNew().run(() -> runRecords.persist(record));

        var latest = QuarkusTransaction.requiringNew().call(() -> enrichmentRuns.latestFor(request.id)).orElseThrow();

        assertThat(latest.status()).isEqualTo(RunStatus.CONFLICT);
        assertThat(latest.steps()).containsExactly(
                new StepReport("NlSubmissionEnricher", "NlEuidEnricher", StepStatus.OK, null),
                new StepReport("NlReviewEnricher", "NlKvkEnricher", StepStatus.FAILED, "register unavailable"),
                new StepReport("NlReviewEnricher", "ViesEnricher", StepStatus.TIMED_OUT, null));
    }
}
