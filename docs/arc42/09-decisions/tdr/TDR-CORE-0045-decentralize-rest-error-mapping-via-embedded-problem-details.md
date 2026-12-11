---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0045: Decentralize REST Error Mapping via Embedded Problem Details

*Date: 2026-08-25*  
*Status: Accepted*  
*Deciders: Junie, User*

## Context and Problem Statement

The `GlobalExceptionMapper` currently acts as a central registry for every domain exception in the ASR service. It maps each exception to an RFC 9457 Problem Detail response. 

This approach has several drawbacks:
1. **High Coupling**: The mapper imports exceptions from every module (`onboarding`, `participant`, `document`, etc.), violating the spirit of the "Module Seam Pattern" (ADR-00022).
2. **Maintenance Burden**: Every new business exception requires a corresponding entry in the mapper, leading to a large, cluttered class that is frequently touched.
3. **Risk of Omission**: Developers may forget to add a mapper for a new exception, causing it to fall through to a generic 500 error.

The goal is to move the knowledge of *how* an exception should be presented to the API consumer into the domain exception itself, while avoiding a direct dependency on the REST-layer wire DTOs.

## Considered Options

### Option 1: Maintain Central Mapper (Current)
- **Description**: All exceptions mapped in `GlobalExceptionMapper`.
- **Pros**: REST-specific error shapes are localized in one package. Domain exceptions remain "pure" (mostly `RuntimeException` + message).
- **Cons**: High coupling; linear growth of the mapper; high maintenance.

### Option 2: Embed REST DTOs in Exceptions
- **Description**: Exceptions carry a `toProblem()` method returning a `ProblemDetails` record.
- **Pros**: Direct and simple mapping.
- **Cons**: Domain exceptions explicitly depend on REST-wire DTOs, leaking API concerns into business logic.

### Option 3: Shared `ProblemDetailProvider` Interface (Chosen)
- **Description**: Define a lightweight interface that domain exceptions implement to provide the metadata needed for a Problem Detail (status, URN, title, errors).
- **Pros**: Decouples the mapper from individual exceptions; avoids leaking full REST DTOs into the domain; allows for generic handling of all "problematic" exceptions.
- **Cons**: Requires a shared package for the interface and its basic dependencies (like `ViolationError`).

## Decision Outcome

**Chosen option**: Option 3. Introduce a `ProblemDetailProvider` interface and a corresponding `ProblemException` base class that exceptions implement and extend.

### Rationale
This option provides the best balance between decoupling and encapsulation. The domain exception knows *why* it is a problem and *what* the failure key should be, while the REST layer remains responsible for the final serialization of the `ProblemDetails` response. 

The `ProblemException` base class satisfies framework-level constraints (e.g., Quarkus RESTEasy Reactive) that require exception mappers to operate on types extending `Throwable`.

The inclusion of an ArchUnit rule ensures that the "forgotten mapper" problem is solved by requiring every domain exception to explicitly declare its mapping by extending the base class.

### Consequences
- **Positive**: 
    - `GlobalExceptionMapper` is reduced to a few generic methods.
    - New exceptions are automatically mapped if they implement the interface.
    - Domain modules control their own failure vocabulary (URNs and keys).
- **Negative**: 
    - Domain packages will depend on a shared `error` or `common.error` package.
- **Neutral**: 
    - Standard Java/infrastructure exceptions (like `IOException`) will remain in the central mapper.
    - Introduction of a domain-level `OwnershipDeniedException` to replace `java.lang.SecurityException` for owner-scoped endpoints.

## Implementation Plan

1. **Phase 1**: Move `ViolationError` and define `ProblemDetailProvider` / `ProblemException` in a shared `org.bdinetwork.asr.error` package (refactored as a "common error model" seam).
2. **Phase 2**: Refactor `GlobalExceptionMapper` to use a generic `@ServerExceptionMapper` for the `ProblemException` base class and remove specific domain mappings.
3. **Phase 3**: Migrate existing exceptions to extend the base class, using intermediate classes like `ConflictProblemException` to reduce boilerplate.
4. **Phase 4**: Add ArchUnit rules to enforce that all classes in `*.exceptions` extend `ProblemException`.

## Related Documents

- [ADR-00022: Module Seam Pattern](../00022-module-seam-pattern.md)
- [TDR-CORE-0047: Frontend i18n for Onboarding Refusal Messages](TDR-CORE-0047-frontend-i18n-onboarding-refusal.md)
- [Coding Standards (§3: Error Handling)](../../08-crosscutting/bdi-coding-standards.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-25 | Accepted | Initial proposal drafted and implemented during grilling/coding session. |
| 2026-08-27 | Accepted | COMP-858: factual correction — Related Documents citation retargeted from TDR-CORE-0044 to TDR-CORE-0047 after that record was renumbered. Decision unchanged. |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
