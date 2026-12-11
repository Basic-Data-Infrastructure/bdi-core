---
derived-from: []
derived-at: initial
---

# Association Register (ASR) Context

Condensed summary of domain concepts and rules for the Association Register.

## Language

### Onboarding

**Onboarding Request**:
A formal request to become a participant in the network. Holds one or more Legal Entity Identifiers (ADR-00011). Tracked
by its submission date (`submittedAt`) and its last modification date (`updatedAt`). _Avoid_: Signup, registration

**Legal Entity Identifier**:
A unique identifier for a legal entity (e.g., KvK number). Validation state and audit trails are managed generically via
**AttributeWithEvidence** (TDR-CORE-0007). _Avoid_: ID, business number

### Evidence & Documents

**Evidence**:
A link between a Legal Entity Identifier and a Document, representing proof provided for a specific attribute (e.g.,
proof of registry). Each identifier on an Onboarding Request carries its own list of evidence (ADR-00014). _Avoid_:
Attachment, proof link

**Document**:
A stored file containing bytes and metadata (MIME type, size, expiry) in the standalone document store. _Avoid_: File,
blob, upload

**Evidence Details**:
Specialized data associated with an **Evidence** item, such as the `actingSubjectPseudonym` for eHerkenning (where it
proves control over an identifier) or the `fileName` for Documents. As a downstream Marketplace example, documents can
be downloaded by the request owner or an admin via the evidence-specific download endpoint (TDR-MARKETPLACE-0097).

### Enrichment

**Enricher** [candidate]:
A per-country producer that derives additional admission data for an Onboarding Request (ADR-00026). Discovered via CDI,
resolved by intake country, belongs to a **Trigger Family**. Never called from a read path — the Evaluator stays pure.
_Avoid_: Validator, verifier (those attest existing values; an Enricher produces absent ones)

**Trigger Family** [candidate]:
Which onboarding trigger an Enricher fires on — **Submission** (deterministic, offline; fires on submit/resubmit) or
**Review** (networked/register-polling; fires on review-start). An Enricher declares its family by the SPI it implements
(`SubmissionEnricher` / `ReviewEnricher`).

**Enrichment Run** [candidate]:
One orchestrated execution of the supporting Enrichers for a request, bracketed evaluate → enrich → evaluate and
reported as an `EvaluationDelta`, with a per-Enricher outcome (OK, nothing-to-run, failed) and any blocked identifier
writes.

**Enrichment Fact** [candidate]:
One unit of admission data an Enricher derived (ADR-00029). Kinds are open — a derived identifier is one kind among
peers (register facts and VAT-validity verdicts are others), and associations add their own kinds in their own modules.
Persisted only through the **Guarded Evidence Writer**. _Avoid_: Derived identifier (as the umbrella term — it names
only one kind)

**Fact Recorder** [candidate]:
The recorder for one Enrichment Fact kind (`EnrichmentFactRecorder`), CDI-discovered and resolved per fact by the
dispatcher. Translates a fact into writes; receives only the **Guarded Evidence Writer**. A kind without a recorder
fails its Enricher loudly; two recorders for one kind refuse startup.

**Guarded Evidence Writer** [candidate]:
The only write vocabulary a Fact Recorder receives (ADR-00029): a B3-guarded identifier write (collision-safe, trust
inherited from the source identifier) and an append-only Evidence write. It applies the **Attribute Trust** policy — the
lock's policy lives there; the guard and writer enforce it on every write path, bypassable by no fact kind, core or
association.

**Attribute Trust** [candidate]:
The one policy answering every trust question about an attribute's validation status (COMP-371): the legal manual
verify/reject edges (Pending is the only state an action moves), the status a derived identifier inherits from its
source (never more than the source has earned), and whether enrichment may overwrite an earlier derivation (Automatic
evidence and not Verified). A new attribute always starts Pending — the status is never absent.

**Boolean Attribute Id** [candidate]:
The SPI identity of one top-level accept/reject decision a country evaluator declares (e.g. `authorised-to-sign`).
Renamed from **Onboarding Decision** to read as what it names — a boolean attribute, not the act of deciding it.
_Avoid_: Onboarding Decision, Decision

**Attribute Requirement** [candidate]:
The evaluator's grouping of **Onboarding Requirement**s that back one **Boolean Attribute Id** (TDR-CORE-0016). Renamed
from **Decision Evidence** — this is a list of checks, not the **Evidence** entity a check may read. One requirement
may back several groups; group order then requirement order fixes where a `CheckResult` lands. _Avoid_: Decision
Evidence; calling the backing requirements "evidence"

**Onboarding Decision Attribute** [candidate]:
The admin's stored answer to one **Boolean Attribute Id**, written when a request is accepted or rejected (COMP-530,
COMP-681). One row per declared decision per decision act; also the row shape used for other boolean attributes not
tied to an admin decision (e.g. **Terms and Conditions Signed**, by its `type`). Renamed from **Onboarding Decision
Acceptance**. Implements **AttributeWithEvidence**. _Avoid_: Onboarding Decision Acceptance

### Systems and Participation

**Participant**:
Any organization that has been successfully onboarded to the Association and has accepted its terms and conditions.

**System** [candidate]:
A digital component or application operated by a **Participant** to interact with the association's network. Each system is
represented by a unique identity (Keycloak client) and can be managed, audited, and suspended independently. _Avoid_:
Client, application

**Suspension** [candidate]:
A temporary state of a **System** where it is prevented from authenticating or obtaining tokens, while its configuration
and data remain preserved. In the reference association, this is implemented by disabling the system's Keycloak client. _Avoid_: Disable,
deactivate

### Governance

**Terms and Conditions**:
A versioned legal agreement that participants must accept. Each version is scoped to a locale and linked to a
**Document** containing the PDF text. At most one version can be "current" for a specific locale at any time. Versioning
is independent per locale. _Avoid_: T&C, legal terms

**Terms and Conditions Signed** [candidate]:
An attribute signaling that a participant legally complies with the Terms and Conditions. Recorded as the
**Onboarding Decision Attribute** row with `type` `terms-and-conditions-accepted`, labelled *Terms & conditions signed*:
created at signing, carrying the signature evidence, and answered by the admin on the decision route — not its own
entity (superseding TDR-CORE-0014's original `TermsAndConditionsSigned` entity design).

**Terms and Conditions Signature**:
A record of a **User** accepting a specific version of **Terms and Conditions**. Serves as evidence for the **Terms and
Conditions Signed** attribute.

**Email Provider** [candidate]:
A seam for sending emails from the ASR core. Supports multiple implementations (SMTP, Azure Communication Services) and
uses Quarkus Qute for templating (TDR-CORE-0103).
