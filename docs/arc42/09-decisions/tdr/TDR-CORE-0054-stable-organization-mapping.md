---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0054: Stable Mapping of Participants to Keycloak 26 Organizations

*Date: 2026-09-10*  
*Status: Proposed*  
*Deciders: Junie*

## Context and Problem Statement

The Association Register (ASR) manages BDI Participants and their identities in Keycloak 26 using the Organizations feature. We need a mapping strategy between BDI Participants and Keycloak 26 Organizations that satisfies three core requirements:
1. **Durable**: Technical identifiers used in security tokens and OIDC scopes (`organization:<alias>`) must remain immutable during the lifetime of a participant to avoid breaking API integrations and resource server authorization logic.
2. **Recognizable**: Administrative interfaces, logs, and token metadata should provide human-readable context (Legal Name, business register identifiers like KvK or EUID) so administrators and developers can identify organizations without manual database lookups.
3. **Volatility-Insulated**: Changes to a participant's legal name, brand, or business register identifiers must not force a technical handle rename or create stale, misleading handles.

### Keycloak 26 Organization Field Semantics

In Keycloak 26 Organizations, the following fields are available:

| Field | Mapping Source | Durability | Exposure |
| :--- | :--- | :--- | :--- |
| **`id`** | Keycloak Internal (UUID) | **Durable.** Internal technical ID. | **Low.** Internal API; hidden in tokens by default unless `addOrganizationId` switch is enabled. |
| **`alias`** | **`Participant.id`** (UUID) | **Durable.** Permanent machine-handle. | **High.** Used in `organization:<alias>` scopes, organization claim keys, and login form submit values (`kc.org`). |
| **`name`** | `legalName` + an owner-selected disambiguating label in brackets `(${primaryIdentifierLabel})` (bounded to 255 chars) | **Mutable.** Current display name. | **High.** Rendered on Keycloak's organization selection screen (`select-organization.ftl`), Admin UI, and token metadata. |
| **`description`** | Admission Context | **Mutable.** Contextual summary. | **Low.** Visible in Admin UI (not exposed to the login theme context). |
| **`attributes`** | `legal_identifiers` | **Mutable.** Verified registration data. | **High.** Mapped to `legal_identifiers` claim ([TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)). |

### Design Strategy

1. **Stable Identity (Machine-Focus)**: The Keycloak `alias` is mapped to the BDI `Participant.id` in the format `participant-{uuid}`. This guarantees that OIDC scopes (e.g., `organization:participant-42c3...`) and the key in the `organization` claim remain constant for the life of the participant, even if their legal identity (KvK) or name changes.
2. **Rich Metadata & UI Display (Human-Focus)**: Keycloak `name` holds the participant's `legalName` with an owner-selected disambiguating label (the reference association's current example is `North Sea Logistics B.V. (KvK 12345678)`). Keycloak enforces uniqueness on both `alias` (`UK_ORG_ALIAS`) and `name` (`UK_ORG_NAME`) within a realm; the organization owner selects a suitable display label and admission policy. In addition, `description` and `attributes` store human-recognizable details and protocol mappers include these in tokens and claims.
3. **Volatility Insulation**: By decoupling the stable `alias` from volatile business data (KvK/Legal Name), we prevent breaking API implementations or creating misleading scopes when a participant undergoes a legal change.
4. **Consistency**: This approach aligns with [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md), using Keycloak organization attributes as the authoritative source for the `legal_identifiers` claim in issued tokens; the attributes' values are supplied by each deployment's policy and integration.

## Considered Options

### Option 1: Recognizable Alias (Derived from Legal Identifier)
- **Description**: Mint the Keycloak `alias` by slugifying the primary legal identifier (e.g., `urn_iso6523_0106_12345678`), as originally specified in [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) §6 under COMP-388.
- **Pros**: Tokens and scopes are immediately recognizable (e.g., `organization:urn_iso6523_0106_12345678`).
- **Cons**: If the legal identifier changes (e.g., participant re-registers, gets a new KvK number, or corrects an erroneous identifier), the `alias` must either become stale/wrong or be renamed. Renaming an `alias` in Keycloak is technically possible but breaks existing OIDC scopes and token-based access decisions in Resource Servers. In addition, user-defined or name-derived handles introduce collisions and rename complexity.

### Option 2: Stable Alias (`participant-{uuid}`) with Recognizable Metadata
- **Description**: Map the Keycloak `alias` to `participant-{uuid}` using the `Participant.id`. Store the human-recognizable details in Keycloak's `name` (`legalName`), `description` ("Admitted from onboarding request {id}"), and custom attributes (`legal_identifiers` per [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)).
- **Pros**: 100% durability. Scopes (`organization:participant-{uuid}`) never break. Recognizability is achieved via the `name` field in the Admin UI and the `legal_identifiers` and organization metadata claims in tokens.
- **Cons**: Scopes alone are not human-readable without looking at the token metadata or querying the mapping.

## Decision Outcome

**Chosen option**: Option 2: Stable Alias (`participant-{uuid}`) with Recognizable Metadata.

> **Core boundary.** Core owns the stable alias and provider-neutral organization metadata contract. The reference association's primary-identifier labels, admission checks, and country-specific mapping below illustrate one policy and implementation; Core does not require the named Marketplace checks or that association's country table.

### Rationale & Key Decisions

1. **Alias as Stable Anchor**: Durability of technical handles is paramount for a stable ecosystem. Business identifiers like KvK numbers and legal names are volatile and can change during the lifecycle of an entity (mergers, rebrandings, corrections). Using the internal BDI UUID for the technical `alias` guarantees stability for integrations and scopes.
2. **Metadata for Recognizability**: Keycloak's organization mappers provide recognizability within the token rather than embedding mutable strings in the technical identifier itself.
3. **De-prioritizing Slugified Handles**: Rejecting name- or scheme-derived handles avoids the operational burden and technical debt of managing handle renames, collisions, and namespace escaping.

### Technical Design

#### 1. Stable Alias Mapping
- **Alias Format**: `participant-{uuid}` (e.g., `participant-42c3e46f-2477-44d7-a85b-d3b43f6b31fa`).
- Standardized across participant admission to ensure permanence.

#### 2. Metadata Synchronization
In `ParticipantAdmissionImpl.grantOrganization`:
- Set Keycloak `name` to the participant's `legalName` disambiguated with the primary business register identifier formatted via `SchemeDisplay` (e.g. `"${legalName} (${identifierLabel})"` such as `"North Sea Logistics B.V. (KvK 12345678)"`), bounded to 255 characters to fit Keycloak's `ORG.NAME` column. This satisfies Keycloak's unique constraint on `ORG.NAME` while preserving human recognizability.
- Synchronize all verified identifiers (`Status.Verified`) to the Keycloak `legal_identifiers` organization attribute (per [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)).
- Set Keycloak `description` to contextual summary (e.g., `Admitted from onboarding request {id}`).

#### 3. Token Mapper Configuration (Policy)
- The `organization` scope mapper is configured to include organization name and attributes.
- The `legal_identifiers` client scope maps the organization attribute to the top-level claim per [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md).

#### 4. Repurposing the Country Scheme Gate
The reference association's current implementation repurposes `identifier.alias-scheme` (`AliasSchemeIdentifierCheck`) and `OrganizationAliasSchemes` to ensure that an onboarding request carries a primary legal identifier (e.g. KvK) for metadata quality and recognizability before approval. This is an association policy example: the Core stable-alias contract does not require a particular check or a verified identifier before admission.

#### 5. Organization Picker Display Semantics
In Keycloak 26, `OrganizationAuthenticator` challenges `select-organization.ftl` when a user belongs to multiple organizations.
- **Button label**: Keycloak's FreeMarker template renders `${organization.name!}` (`SelectOrganization.tsx` in Keycloakify renders `name ?? alias`). Keycloak's `OrganizationBean` does not expose `description` to the template context. Setting `name` to the disambiguated legal company name (e.g. `North Sea Logistics B.V. (KvK 12345678)`) ensures clear, distinct labels for multi-org users while satisfying Keycloak's unique constraint on `ORG.NAME`.
- **Form submission and element ID**: The button's value is `<input type="hidden" name="kc.org" value="${organization.alias}"/>` and its DOM ID is `id="organization-${organization.alias}"`. This keeps selection stable and bound to `participant-{uuid}` even when legal names change.

#### 6. Primary Identifier Invariants and Collision Guarantees
The following domain invariants guarantee uniqueness and correctness for organization names derived at admission:
- **Association-owned admission policy**: each association chooses whether its admission rules require an existing, verified primary business register identifier. The named checks and their composition in the reference association's implementation are examples, not a Core requirement.
- **Collision Prevention via Owner-Selected Identifier Labels**: where an owner uses a primary identifier in the organization display name, its label helps distinguish organizations while satisfying Keycloak's `ORG.NAME` uniqueness constraint. The owner chooses which identifier and label policy applies.
- **Zero Orphan Collision via Rollback Compensation**: `ParticipantAdmissionImpl` registers an interposed transaction synchronization (`compensateOnRollback`) to delete the newly minted Keycloak organization if admission fails before commit, preventing orphaned Keycloak organizations from causing 409 collisions on subsequent retries.

#### 7. German Participants (Proposed Amendment)
Status: proposed, not yet agreed. §2, §5 and §6 give Dutch examples only; this section says how a German participant is labelled.

- **Label.** A German Handelsregister entry is stored as an EUID ([ADR-00011](../00011-uri-based-legal-entity-identifier-scheme.md)), `urn:bdi:legal-id:euid:DEK1101R.HRB88221`. Its label reads the way German law (§37a HGB: register court and number) and the register itself write it, court first, then register type and number: `Nordwind Fracht GmbH (Hamburg HRB 88221)`, not `Nordwind Fracht GmbH (EUID DEK1101R.HRB88221)`. The court is its full name from the BRIS court table (`bris-court-codes.csv`): `Frankfurt am Main`, never `Frankfurt`, because `Frankfurt (Oder)` is another court. Considered and not chosen: the EUID (unique but unreadable to a German user), the legal name alone (fails `UK_ORG_NAME` for two companies of one name), and `HRB 88221 · Amtsgericht Hamburg` (the letterhead order; longer, and the app's own messages already write `München HRB 98765`).
- **Display.** The picker shows the legal name on the button's first line and the identifier the name ends in on a second, smaller line that is never clamped, so a long legal name cannot hide what tells two organizations apart. The theme splits the name only on a recognised register label in the final brackets (a scheme prefix and value, or a German register type and number with its court), so a legal name that itself ends in other brackets stays whole. The full `name` stays the button's tooltip and accessible name. This display applies to every organization as soon as the theme ships, including today's `EUID …` names; only the label text waits for the backend change below.
- **Uniqueness (§6).** Court names and court codes map one to one in the BRIS table (116 courts, unique after umlaut folding), so `court + type + number` is exactly as unique as the EUID it is derived from, and `ORG.NAME` stays unique. An EUID whose court code is not in the table (an expired code) keeps the `EUID …` label, which is unique too. The longest court name keeps the suffix far below the 255-character bound.
- **Layering.** `SchemeDisplay` is core and country-neutral; the court table lives in the association application's country package (`BrisCourtCodes`). Proposed: a country-supplied display contribution, a seam through which a country package labels the schemes it mints, so the reverse lookup (court code to court name) stays with the table and core gains no German knowledge. Moving the table to core is the alternative. Both call sites read the static `SchemeDisplay.defaults()` today, `ParticipantAdmissionImpl.nameOf` and `IdentifierResp`, so the seam must reach both. The intake form's court options already carry name and code together (`{value, label, code}`), so the same pairing is known on the portal side.
- **One label everywhere.** The admin portal's review header shows the identifier's `label` (`IdentifierResp.label`), so it reads the same `Hamburg HRB 88221` as the picker without a portal change. Its register row shows the raw identifier value first, so the EUID an admin verifies by hand stays visible there. The participant portal's profile view (`ParticipantIdentifierResp`) has no `label` yet and shows the raw value; it needs the field to follow.
- **Existing organizations.** `name` is mutable by design (see the field semantics table above), and the alias, scopes and tokens do not change with it. Proposed: rename the German organizations already minted once, by a one-off sync of `name` from the current label, rather than leaving two label styles side by side.

### Architecture Diagram

```mermaid
graph LR
    subgraph "ASR Service (BDI)"
        PR[ParticipantAdmission] --> OAS[Organization Mapping Logic]
        PR --> PO[ParticipantOrganizations Port]
    end
    subgraph "Keycloak 26 / Token"
        KO[Organization] -- Mapper --> JWT[Access Token]
    end
    PR -- 1. Stable Alias = UUID --> OAS
    PR -- 2. Rich Metadata = Name/KvK --> OAS
    PR -- 3. Create/Update Org --> PO
    PO -- 4. Admin API --> KO
    JWT -- stable handle --> Machine[Resource Server]
    JWT -- metadata --> Human[Log Viewer / Dev]
```

### Consequences

- **Positive**:
  - OIDC scopes (`organization:<alias>`) and token claim keys are permanent and immutable.
  - Resource Servers do not need to support organization renames.
  - Tokens and administrative interfaces remain human-readable via metadata (`name`, `legal_identifiers`).
  - Aligns with [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md) for verified identifier synchronization.
- **Negative**:
  - Administrative logs displaying only the raw scope string require checking the token metadata or database to identify the organization by name.

## Implementation Plan

1. **Step 1**: Finalize technical design and document Keycloak 26 organization field semantics and stable mapping strategy in architecture records ([TDR-CORE-0054](TDR-CORE-0054-stable-organization-mapping.md), [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) §7).
2. **Step 2**: Implement stable mapping and metadata sync in `ParticipantAdmissionImpl.grantOrganization` (setting `name`, `description`, `legal_identifiers`, and `participant-{uuid}` alias).
3. **Step 3**: Update `KeycloakParticipantOrganizations` port and adapters to pass `name` and `description` to the Keycloak Admin API.
4. **Step 4**: The reference association's current implementation repurposes `OrganizationAliasSchemes` and `AliasSchemeIdentifierCheck` for metadata quality assurance rather than alias derivation; each association owns its equivalent policy.

## Related Documents

- [TDR-CORE-0039: Access Token Design and Keycloak Mapping for legal_identifiers Claim](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)
- [TDR-CORE-0002: Onboarding stores registry identifier as identifier URI](TDR-CORE-0002-onboarding-stores-registry-identifier-as-identifier-uri.md)
- [ADR-00003: Separate login identities (users) from participant organisations](../00003-separate-users-and-participants.md)
- [ADR-00006: Token Claim Composition for Participant Context](../00006-token-claim-composition.md)
- [ADR-00031: Onboarding approval promotes the applicant to a Participant](../00031-onboarding-approval-promotes-to-participant.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-10 | Proposed | Initial proposal merging technical design from recognizable-organization-mapping-design.md (COMP-574) |
| 2026-09-10 | Proposed | Clarify Keycloak organization picker display semantics: `name` renders legal name, `alias` anchors selection |
| 2026-10-12 | Proposed | Disambiguate Keycloak organization name with primary business register identifier (e.g. KvK/KBO) to satisfy Keycloak's UK_ORG_NAME uniqueness constraint |
| 2026-11-15 | Proposed | §7 proposed: a German entry's label reads court first (`Hamburg HRB 88221`), not as its EUID; picker shows the identifier on its own line (COMP-2309) |
| 2026-12-08 | Proposed | Clarified that named admission checks and the reference association's country labels are examples, not Core requirements. |
