---
owner: CORE
status: Proposed
lastUpdate: 2026-12-08
---

# TDR-CORE-0115: Owner-Supplied Email Provider Implementations

*Date: 2026-12-08*<br>
*Status: Proposed*<br>
*Deciders: Proposed for BDI Core maintainer review; accountable decider to be confirmed*

## Context and Problem Statement

Accepted [TDR-CORE-0103](TDR-CORE-0103-email-spi.md) defines a reusable `EmailProvider` interface but also names SMTP and Azure Communication Services implementations as part of the Core decision. Concrete mail transports depend on the deploying owner's infrastructure, credentials, and provider choices. The Core contract should not require a particular downstream transport implementation.

## Considered Options

### Option 1: Core provides and selects a default transport

- **Description**: Core includes a concrete SMTP implementation as its default and may include other provider implementations.
- **Pros**: A deployment can send mail without supplying an implementation.
- **Cons**: Core depends on transport libraries and assumes a provider/configuration that may not apply to every adopter.

### Option 2: Core owns the contract; each owner supplies its transport (chosen)

- **Description**: Core owns the provider-neutral `EmailProvider` and request/rendering contract. Each owning deployment supplies and configures a compatible transport implementation.
- **Pros**: Keeps the Core interface reusable and independent of provider credentials and infrastructure.
- **Cons**: A deployment that sends email must include and configure an implementation.

### Option 3: Move email orchestration and the SPI to each application

- **Description**: Each association duplicates the email abstraction and its templates.
- **Pros**: Each application controls its entire mail flow.
- **Cons**: Duplicates shared request and template behavior and risks divergent contracts.

## Decision Outcome

**Chosen option**: Option 2 is proposed for Core maintainer review.

- Core owns the provider-neutral `EmailProvider` SPI, `EmailRequest` contract, and template-rendering boundary.
- A deployment that sends email supplies a compatible provider implementation; Core does not require SMTP, Azure Communication Services, Mailpit, or any other transport.
- Implementations are selected and configured by the owning deployment. Any concrete provider named in Core documentation is an example, not a Core dependency or default.
- This proposal retains the accepted SPI and rendering history in TDR-CORE-0103 and proposes to supersede its concrete provider-selection requirements.

### Rationale

The interface and request model can be shared without forcing every Core consumer to use the same mail transport. Provider-specific authentication, relay selection, and configuration belong with the deployment that owns those credentials and operational concerns.

## Consequences

- **Positive**: Core can expose email capabilities without importing a transport implementation or assuming a vendor.
- **Negative**: Each deployment that sends mail must supply, configure, and test its provider.
- **Neutral**: This proposal does not remove existing SMTP or Mailpit implementations; they remain implementation history and may continue to be used by their current owner.

## Implementation Plan

1. **Review the contract**: confirm with Core maintainers that the existing SPI and request model are provider-neutral.
2. **Scope concrete providers**: document existing provider implementations as examples maintained by their accountable owner.
3. **Implement only if needed**: make a separate code change if Core currently imports or selects a provider implementation.

## Related Documents

- [TDR-CORE-0103](TDR-CORE-0103-email-spi.md) — accepted predecessor and implementation history; proposed supersession of provider-selection requirements.
- [TDR-CORE-0109](TDR-CORE-0109-evolving-to-quarkus-extensions.md) — Core SPI ownership and extension layout.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-12-08 | Proposed | Initial proposal to make Core's email contract independent of transport implementations. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its status changes to `Superseded by TDR-OWNER-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level decisions.*