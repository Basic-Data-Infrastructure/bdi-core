---
owner: CORE
status: Proposed
lastUpdate: 2026-12-07
---

# TDR-CORE-0104: Event-Driven Onboarding Listeners

## Status
Proposed

## Context
Following [TDR-CORE-0013](TDR-CORE-0013-onboarding-lifecycle-listeners.md), `OnboardingRequestListener` implementations were called directly via an `Instance<OnboardingRequestListener>` injection in `OnboardingRequestService` and `OnboardingTransitions`. This meant listeners ran within the active write transaction of the service methods. Failure in a listener (e.g., email provider down) could veto and roll back the entire onboarding process.

## Decision
We will move to a decoupled, event-driven model using CDI events.

1.  **Event DTO**: Introduce `OnboardingStatusChangedEvent` as a record to carry the lifecycle state change data.
2.  **Firing**: Replace `Instance<OnboardingRequestListener>` with `Event<OnboardingStatusChangedEvent>` in `OnboardingRequestService` and `OnboardingTransitions`.
3.  **Observation**:
    *   **Auditing and Logging**: Observe the event with `@Observes(during = TransactionPhase.AFTER_SUCCESS)` to ensure they only run after a successful commit and cannot roll back the transaction.
    *   **Auditing**: Additionally uses `@Transactional(Transactional.TxType.REQUIRES_NEW)` as it runs after the main transaction has committed but still requires its own persistence context.
    *   **Email**: Observes with `AFTER_SUCCESS` and executes asynchronously (via `CompletableFuture.runAsync`) to avoid blocking the response thread for a slow side effect.
4.  **Interface Removal**: The `OnboardingRequestListener` SPI interface is removed as dispatch is now handled by CDI types.

## Consequences
- **Robustness**: Side effects like email sending can no longer veto the core onboarding process.
- **Performance**: Asynchronous email delivery improves response time for the intake and transition endpoints.
- **Decoupling**: The core services no longer know about specific listener implementations, only that they fire an event.
- **Testability**: Tests for listeners can now be more isolated, although integration tests require waiting for asynchronous side effects.
