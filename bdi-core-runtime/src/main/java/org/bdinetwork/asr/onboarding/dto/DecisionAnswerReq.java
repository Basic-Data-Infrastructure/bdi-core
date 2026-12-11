package org.bdinetwork.asr.onboarding.dto;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// Body of the admin's assessment verbs — verify and reject of an identifier or a decision, approve, reject and expire
/// of an evidence, and expire of a judgement: the reason for the assessment. Each verb refuses a body without a
/// non-blank reason; the reason is written to the assessment's audit record and shown on its Activity event.
///
/// @param reason the admin's reason for the assessment; the wire contract requires it, though a body that omits it still
///               reads, so the verb can answer with its own problem
public record DecisionAnswerReq(@Schema(required = true) @Nullable String reason) {
}
