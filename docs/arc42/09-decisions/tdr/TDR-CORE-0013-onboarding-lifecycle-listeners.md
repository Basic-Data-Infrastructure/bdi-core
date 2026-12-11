---
owner: CORE
status: Accepted
lastUpdate: 2026-12-07
---

# TDR-CORE-0013: Onboarding Lifecycle Listeners

## Status
Accepted

## Context
The onboarding request lifecycle involves several state transitions (Intake, Under Review, Approved, Rejected, etc.). Initially, side effects like logging or auditing were hardcoded or deferred within the transition logic. We need a way to extend the lifecycle with cross-cutting concerns without cluttering the core transition logic.

## Decision
We will introduce an `OnboardingRequestListener` SPI that allows multiple components to react to status changes and the initial intake of an onboarding request.

1. **Interface**: Create `OnboardingRequestListener` in core, at its owning domain module's root package
   (per-domain SPI layout, TDR-CORE-0109's amendment; not the single catch-all `org.bdinetwork.asr.spi`, retired by
   COMP-1033..1035).
2. **Signature**: `void onStatusChanged(OnboardingRequest request, @Nullable Status from, Status to, @Nullable Actor actor, @Nullable String note)`.
3. **Integration**: Inject `Instance<OnboardingRequestListener>` into `OnboardingTransitions` and `OnboardingRequestService`.
4. **Triggering**:
    - Trigger during initial intake (`save`) with `from = null`.
    - Trigger during all transitions in `OnboardingTransitions`.
5. **Implementations**:
    - `LoggingOnboardingRequestListener`: logs all state changes at INFO level.
    - `AuditingOnboardingRequestListener`: records all changes to the append-only `AuditRecorder` trail.

## Consequences
- Decouples side effects (logging, future auditing) from the core transition logic.
- Enables easy addition of new listeners for future requirements (e.g., email notifications, external system synchronization).
- Standardizes how we capture and report on the lifecycle of an onboarding request.

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-12-07 | Accepted | Corrected the heading ID to match the migrated record identity. |
