package org.bdinetwork.asr.participant.internal;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.entity.Participant;

/// A `QuarkusMock`-installable [ParticipantAdmissionImpl] whose every [#admit] throws. It stands in for whatever can go
/// wrong while admitting (a constraint violation, an exhausted connection), so a test can assert that the approve
/// transaction rolls back as a whole. It extends the production bean because Quarkus requires a mock to be assignable to
/// the resolved bean's own class. Install it through
/// [org.bdinetwork.asr.participant.ParticipantFixtures#failEveryAdmission].
public class FailingParticipantAdmission extends ParticipantAdmissionImpl {

    /// The message the rollback tests match on.
    public static final String FAILURE = "admission failed on purpose";

    @SuppressWarnings("NullAway") // never reached: admit() is overridden and touches no collaborator
    public FailingParticipantAdmission() {
        super(null, null, null, null, null, null, null, null);
    }

    @Override
    public Participant admit(OnboardingRequest request, Actor actor) {
        throw new IllegalStateException(FAILURE);
    }
}
