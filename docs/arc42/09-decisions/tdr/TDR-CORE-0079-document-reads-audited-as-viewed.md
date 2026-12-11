---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0079: Document Reads Are Audited as `Viewed`, Fail-Closed, and Shown Grouped to Admins

*Date: 2026-10-14*  
*Status: Accepted*  
*Deciders: Hartmut Benz*

## Context and Problem Statement

Stored documents hold personal and company data. The audit trail recorded who changed a document but not who read one, so an admin could not tell whether a mandate or register extract had been opened, by whom, or when (COMP-1640).

## Considered Options

### Option 1: Audit at the read path, fail-closed (chosen)
- **Description**: `DocumentServiceImpl` writes the `Viewed` record in the read's transaction.
- **Pros**: One write point covers all three routes; an unaudited read cannot succeed.
- **Cons**: Every download adds a write, and an audit outage blocks downloads.

### Option 2: Audit in each REST resource
- **Description**: Each route records its own read.
- **Pros**: The route knows its own context.
- **Cons**: Three write points, and a new route can skip the audit.

### Option 3: Best-effort audit
- **Description**: Record the read and ignore a failed write.
- **Pros**: Downloads survive an audit outage.
- **Cons**: A read can go unrecorded.

## Decision Outcome

1. **A `Viewed` action.** `Action` gains `Viewed`, and changeset `017-audit-record-action-viewed` adds it to `audit_record_action_check`. A read is recorded as an `audit_record` with entity type `Document`, entity key the document id, actor the reader's Keycloak `sub`, and payload `{fileName, evidenceId?}`. `evidenceId` is present when the read went through an evidence.
2. **Recorded at the read path.** `DocumentServiceImpl.read` and `readTrusted` write the record, so each of the three routes (identifier-evidence download, compliance-evidence download, `GET /v1/documents/{id}`) is covered by one write point. `readTrusted` and `EvidenceService.downloadDocument` take the caller and the evidence id for this.
3. **Fail-closed.** The record is written in the read's transaction before any bytes are opened. When the write fails, the read fails and the response carries no document bytes.
4. **One record per read.** Reading a document three times writes three records. Nothing is deduplicated in storage.
5. **Grouped in the feed.** The request's activity feed (`GET /v1/onboarding-requests/{requestId}/activity`) shows one `document-viewed` entry per (reader, document, calendar day in `Europe/Amsterdam`), carrying the reader's name, the file name, the read count and the latest read time. Only `Viewed` records count: a type or expiry correction on the same document is not a read. A read belongs to a request when its `evidenceId` is one of that request's evidence, or, when it names no evidence, when no other request links the document. A document several requests share, such as the current Terms and Conditions, therefore shows a read only in the request it was read through, and a `GET /v1/documents/{id}` read of it in none.
6. **Admin-only.** The activity feed and `GET /v1/audit-records` are restricted to the association-admin role, so an applicant never sees who read their documents. The participant activity feed ignores `Viewed` records. Any future applicant-facing feed that shows reads must strip the reader's identity from them.

## Consequences

- Every download adds one row and one write to the download's transaction.
- The Amsterdam day, not UTC, decides which reads share an entry: a read at 23:30 and one at 00:30 local time are two entries.
- The admin portal renders `document-viewed` through its activity presentation, in en-GB, nl-NL and de-DE.

## Related Documents

- [TDR-CORE-0005: Audit Payload Is a Mapper-Serialized Free-Form Representation](TDR-CORE-0005-audit-payload-is-mapper-serialized-free-form-representation.md)
- [TDR-CORE-0041: Reliable Audit for External Actions](TDR-CORE-0041-reliable-audit-for-external-actions.md)
- [TDR-CORE-0051: Descriptive Audit Log with Actor Resolution](TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-14 | Accepted | Initial proposal drafted and accepted |
