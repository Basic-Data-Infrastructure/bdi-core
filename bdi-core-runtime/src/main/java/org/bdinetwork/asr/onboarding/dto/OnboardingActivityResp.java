package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.common.NameResolution;
import org.jspecify.annotations.Nullable;

/// One event in a request's activity feed (COMP-424): a real status transition, a marker/lifecycle act (flag, unflag,
/// delete), a reminder sent, or a note added — read directly off the audit trail and the notes table, never derived from
/// the request's current status. Ordering: newest first by {@link #occurredAt}. A tie (the same instant) is broken in an
/// unspecified-but-stable order: audit rows tie-break against each other by `id` descending (an arbitrary but repeatable
/// order — the id is a random UUID, not an insertion sequence), and a note tied with an audit row at the same instant
/// always sorts after it, because the merge is a stable sort over the audit rows followed by the notes, in that append
/// order.
///
/// @param kind               what happened: a real transition's target status lowercased and hyphenated (e.g.
///                           `"approved"`, `"sent-back"`, `"needs-review"`, `"cancelled"` and `"archived"`), or one of
///                           `"flagged"`, `"unflagged"`, `"deleted"`, `"reminder-sent"`, `"note-added"`, an evidence
///                           verdict `"evidence-<status>"`, an applicant document upload `"evidence-uploaded"` or its
///                           replacement `"evidence-replaced"`, a completed eHerkenning step-up `"eherkenning-verified"`
///                           or `"eherkenning-mismatch"`, or an acceptance decision being answered —
///                           `"decision-verified"`, `"decision-rejected"`, or the reads of one document by one reader on
///                           one Europe/Amsterdam day `"document-viewed"`, or an admin's identifier verdict
///                           `"identifier-verified"` / `"identifier-rejected"`, `"created"` for a seeded request's
///                           creation, or `"unknown"` for a payload that matches no known shape. `"unarchived"` appears
///                           on legacy rows only.
/// @param actor              the acting identity's Keycloak `sub`; null when none is recorded (an anonymous intake)
/// @param actorName          the acting identity's display name, resolved at read time; null unless `actorResolution` is
///                           `Known`
/// @param actorResolution    whether the actor was named, is a former user, or could not be named because the identity
///                           provider failed to answer; null when no actor is recorded
/// @param occurredAt         when the event happened
/// @param reason             the decision note, the flag/unflag reason, the note's own text, or — on an answered
///                           acceptance decision — that decision's id; on an identifier verdict — the identifier's
///                           display label (scheme and value, e.g. `KvK 68750110`); null when the event carries none
/// @param overrideReason     on an acceptance decision answered against its advice, the admin's reason for the override;
///                           null on every other event
/// @param overriddenCheckIds on a decision verified against its advice, the not-good backing checks it overrode, in the
///                           decision's own order; null on every other event, never empty
/// @param fileName           on an `"evidence-uploaded"` or `"evidence-replaced"` event, the name of the uploaded file;
///                           on a `"document-viewed"` event, the name of the document read; null on every other event
/// @param readCount          on a `"document-viewed"` event, how many times that reader read that document on that
///                           Europe/Amsterdam calendar day; null on every other event
/// @param verdictReason      on an admin's assessment — an identifier, evidence, judgement or decision verdict — the
///                           reason the admin gave for it; null on every other event, and on a verdict recorded before a
///                           reason was required
public record OnboardingActivityResp(
        String kind,
        @Nullable UUID actor,
        @Nullable String actorName,
        @Nullable NameResolution actorResolution,
        Instant occurredAt,
        @Nullable String reason,
        @Nullable String overrideReason,
        @Nullable List<String> overriddenCheckIds,
        @Nullable String fileName,
        @Nullable Integer readCount,
        @Nullable String verdictReason) {
}
