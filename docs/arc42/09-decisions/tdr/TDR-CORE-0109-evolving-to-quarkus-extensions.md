---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0109: Evolving from Package-based Plugins to Quarkus Extensions

## Historical ADR Approval Status

This table records the governance history of the former ADR; it does not change the TDR's current status.

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-06-08 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Not Required | — |
| BDI Conformance Team | Proposed | — |
| BDI Framework Team | Pending | — |

## Context and Problem Statement

ADR-00009 established a three-layered package structure (`org.bdinetwork`, `org.bdinetwork.marketplace`, and an association's own package root, `<association>`) within a single repository to facilitate rapid development while maintaining logical separation. 

As the BDI ecosystem grows, we anticipate the need to deliver these layers as independent JAR files that can be "plugged in" to a core distribution. We need a roadmap to move from compile-time package separation to build-time or deployment-time artifact composition without re-architecting the application logic.

## Considered Options

### Option 1: Package-based SPI (Status Quo)
- **Description**: All layers reside in the same Maven module but use distinct package roots.
- **Mechanism**: Standard Jakarta CDI injection with `@Alternative` and `@Priority`.
- **Pros**: Zero infrastructure overhead, fast refactoring, easy debugging.
- **Cons**: Harder to distribute individual plugins without the core source.

### Option 2: Multi-module Artifacts (Intermediate)
- **Description**: Move `org.bdinetwork.bdi.spi` to a standalone `bdi-spi` Maven module.
- **Mechanism**: Marketplace and association implementations move to their own modules/repositories.
- **Pros**: Enables independent versioning and distribution.
- **Cons**: Increased overhead in CI/CD and dependency management.

### Option 3: Quarkus Extensions (Target)
- **Description**: Implementation modules are wrapped as Quarkus Extensions.
- **Mechanism**: Use Quarkus build-time scanning to optimize plugin discovery and native compilation.
- **Pros**: Optimized for GraalVM, best integration with Quarkus ecosystem, supports "drop-in" JARs via classpath scanning.
- **Cons**: Requires specialized Quarkus extension development knowledge.

## Decision Outcome

**Chosen option**: A phased approach starting with Option 1, transitioning to Option 2 for distribution, and targeting Option 3 for final optimization.

### Rationale

- **Continuity**: The CDI-based SPI pattern implemented in Phase 1 is the foundation for Quarkus Extensions. Moving to Phase 2 or 3 will not require changes to the `AssociationProvider` interface or its consumers.
- **Simplicity**: Starting with a single repo avoids the "dependency hell" of managing multiple versions of SPIs while the API is still volatile.
- **Native Support**: Quarkus Extensions are the only way to ensure that "drop-in" logic is properly optimized and compiled when targeting GraalVM Native Images.

## Consequences

- **Positive**:
    - Clear migration path from "monolith" to "plugin-host" architecture.
    - Decouples implementation speed of the association from the BDI Core stabilization.
- **Negative**:
    - Future transition to extensions requires understanding of the Quarkus Extension API (deployment vs. runtime modules).
- **Neutral**:
    - Developers must ensure every implementation JAR contains a `META-INF/beans.xml` to be discoverable by the CDI container.

## Implementation Plan

1. **Phase 1 (Current)**: Maintain the package-based SPI using CDI `@Alternative` and `@Priority` within the `asr-service` module.

### Example Code (Phase 1)

The following example shows how the `AssociationProvider` SPI is implemented across different layers using CDI.

**1. SPI Interface (illustrative — see the per-domain layout amendment below for where a real interface lives today)**
```java
public interface AssociationProvider {
    String getLegalName();
    String getFriendlyName();
}
```

**2. Default Implementation (`org.bdinetwork.marketplace.asr`)**
```java
@ApplicationScoped
public class ExampleMarketplaceAssociationProvider implements AssociationProvider {
    @Override
    public String getLegalName() {
        return "Example Legal Name";
    }

    @Override
    public String getFriendlyName() {
        return "example plugin name";
    }
}
```

**3. Association-Specific Override (`<association>.asr`)**
```java
@ApplicationScoped
@Alternative
@Priority(1)
public class ExampleAssociationProvider implements AssociationProvider {
    @Override
    public String getLegalName() {
        return "Example Association i.o.";
    }

    @Override
    public String getFriendlyName() {
        return "Example Association";
    }
}
```

**4. Consuming the SPI**
```java
@Path("/hello")
public class GreetingResource {
    @Inject
    AssociationProvider associationProvider;

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String hello() {
        return "Hello from ASR Service. Association: " + 
               associationProvider.getFriendlyName();
    }
}
```

2. **Phase 2**: Extract the SPI interfaces and implementations into separate Maven modules when independent distribution becomes a requirement.
3. **Phase 3**: Convert the modules into Quarkus Extensions to leverage build-time optimizations and official plugin support.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [X] Documentation updated
- [ ] Stakeholder approval obtained

## Amendment (COMP-1033/1034/1035, 2026-09-13): per-domain SPI layout replaces the single `org.bdinetwork.asr.spi` catch-all

Phase 1 above was implemented with a single flat package, `org.bdinetwork.asr.spi`, holding every core-owned
SPI interface and value type regardless of which domain it belonged to. In practice this made the package a
catch-all: types owned by onboarding, by attribute/evidence, and types genuinely shared across every module
all lived at the same undifferentiated address, with nothing distinguishing them.

COMP-1033/1034/1035 retired that package. The replacement is per-domain, following the module-seam pattern of
ADR-00022:

- A domain's own SPI types live at that domain module's **root package** (e.g. `org.bdinetwork.asr.attribute`,
  `org.bdinetwork.asr.onboarding`) — the module's behavior seam, not a `.dto`/`.spi` sub-package. This is
  `ModuleBoundaryTest`-enforced: the module root plus the whitelisted seam sub-packages (`dto`, `exceptions`,
  `entity`) are the only surface other modules may reach.
- Types with no single owning domain module moved to `org.bdinetwork.asr.common`, which is deliberately outside
  `ModuleBoundaryTest.MODULES` and therefore reachable from anywhere. This covers two distinct classes of type,
  not one: cross-cutting SPIs that no single domain module owns (e.g. `AssociationProvider`, `EmailProvider`,
  `IdentityResolver`, plus the actor/identifier/normalisation value types COMP-1033 relocated out of
  `org.bdinetwork.asr.spi`), and value types genuinely consumed by more than one enforced module
  (`EnrichmentFact`, `Rollup`). Both classes share the same test: no single enforced domain module is the
  right home, so the type lives outside `ModuleBoundaryTest.MODULES` instead of inside one.
- `org.bdinetwork.asr.spi` no longer exists, in main or test sources.

This amendment does not change Phase 2/3 of the Implementation Plan above (extension modules, then Quarkus
Extensions) — it only corrects where a Phase-1 SPI type is found today, ahead of that later phase.

## Related Documents

- [ADR-00009: Layered Source Code Structure](../00009-layered-source-code-structure.md)
- [ADR-00002: Define a preferred stack](../00002-define-a-preferred-stack.md)
- [ADR-00022: Module Seam Pattern](../00022-module-seam-pattern.md)

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-12-07 | Proposed | Reclassified from former ADR 00010 to TDR-CORE-0109; prior decision history retained. |
