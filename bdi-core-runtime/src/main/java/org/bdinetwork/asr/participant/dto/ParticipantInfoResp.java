package org.bdinetwork.asr.participant.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/// The wire shape [org.bdinetwork.asr.participant.rest.ParticipantInfoResource] returns to Keycloak's
/// `external-claims-mapper` protocol mapper (COMP-470): the `legal_identifiers` claim, omitted entirely when the caller
/// lacks that scope or nothing resolves.
///
/// @param legalIdentifiers the caller's verified legal-identifier URIs, empty when not resolved or not in scope
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ParticipantInfoResp(@JsonProperty("legal_identifiers") List<String> legalIdentifiers) {

    public static final ParticipantInfoResp EMPTY = new ParticipantInfoResp(List.of());
}
