package org.bdinetwork.asr.participant.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.participant.entity.Participant;
import org.jspecify.annotations.Nullable;

/// One row of a participants list — the admin list-all (`GET /v1/participants`) or the caller's own participants (`GET
/// /v1/participants/mine`): just enough to pick one for the profile read, plus the Location and Registered-since columns
/// the admin list renders (COMP-953). `city`/`countryCode` come from the participant's legal entity and are `null`
/// exactly when it has none recorded yet, matching `legalName`'s own nullability.
public record ParticipantSummaryResp(
        UUID participantId,
        @Nullable String legalName,
        Participant.Status status,
        @Nullable String city,
        @Nullable String countryCode,
        Instant createdAt) {
}
