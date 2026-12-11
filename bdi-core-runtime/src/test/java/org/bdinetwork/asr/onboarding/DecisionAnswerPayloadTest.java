package org.bdinetwork.asr.onboarding;

import java.util.List;

import jakarta.inject.Inject;

import org.bdinetwork.asr.onboarding.AttributeTransitions.DecisionAnswer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

/// The decision answer's audit payload reads back from JSON, including rows written before an answer carried a reason
/// and overridden checks: the audit trail is append-only, so the activity feed still reads those. Read the way the
/// activity feed reads it, through the application's own [ObjectMapper] from a parsed payload tree.
@QuarkusTest
@Tag("requires-database")
class DecisionAnswerPayloadTest {

    @Inject
    ObjectMapper mapper;

    @Test
    void aHistoricalPayload_withoutReasonOrOverriddenChecks_readsAsAnAgreeingAnswer() throws Exception {
        var historical = """
                {"decisionId":"authorized-to-sign","from":"Pending","to":"Verified"}""";

        var answer = mapper.convertValue(mapper.readTree(historical), DecisionAnswer.class);

        assertThat(answer.decisionId()).isEqualTo("authorized-to-sign");
        assertThat(answer.kind()).isEqualTo("decision-verified");
        assertThat(answer.reason()).isNull();
        assertThat(answer.overriddenCheckIds()).isEmpty();
    }

    @Test
    void anOverridePayload_roundTripsItsReasonAndCheckIds() throws Exception {
        var written = new DecisionAnswer("valid-registered-company", "Pending", "Verified", "Checked by hand",
                List.of("identifier.euid.verified"));

        var read = mapper.convertValue(mapper.readTree(mapper.writeValueAsString(written)), DecisionAnswer.class);

        assertThat(read).isEqualTo(written);
    }
}
