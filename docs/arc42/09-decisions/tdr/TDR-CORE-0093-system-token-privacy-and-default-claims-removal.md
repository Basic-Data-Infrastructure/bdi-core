---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0093: System Token Privacy and Default Claims Removal

*Date: 2026-11-16*  
*Status: Proposed*  
*Deciders: the association's team*

## Context and Problem Statement

In the `asr-participant` Keycloak realm, tokens issued to Machine-to-Machine (M2M) IT system clients (`system-<uuid>`) via OAuth2 client credentials grant contained Keycloak default session note claims from the `service_account` client scope:
- `clientHost`: The IP address or hostname from which the token was requested.
- `clientAddress`: The IP address of the calling machine.
- `client_id`: The client ID (duplicating standard OIDC `azp`).

In the association's federated data-sharing ecosystem, system access tokens are presented to external data providers (e.g. inland terminals, Portbase) to verify participant identity via the `legal_identifiers` claim. Because tokens are bearer tokens and do not have targeted audience constraints (`aud`), embedding caller IP addresses into the token broadcasts client network and personal metadata to all receiving providers without cryptographic origin binding. For small businesses, home offices, or independent developers, IP addresses constitute personal data under AVG/GDPR, directly conflicting with design principle O11 (prevent personal data leakage where it does not belong).

Furthermore, `client_id` duplicates the standard OpenID Connect / OAuth2 `azp` (Authorized Party) claim.

## Considered Options

### Option 1: Client-level unbinding of `service_account` scope from IT system clients
- **Description**: Modify `KeycloakSystemProvisioner` to make additional Admin API REST calls after client creation to explicitly unbind the `service_account` scope from newly created `system-*` clients, and iterate over all existing clients in live environments.
- **Pros**: Leaves the default `service_account` scope definition untouched in realm templates.
- **Cons**: High operational overhead ($O(N)$ operations across all registered systems), increased provisioning latency due to extra HTTP round-trips, fragile against configuration drift or manual client creations, and leaves the privacy risk open for any other service account client in the realm.

### Option 2: Remove default protocol mappers from the `service_account` client scope
- **Description**: Delete the 3 protocol mappers (`Client Host`, `Client ID`, and `Client IP Address`) from the `service_account` client scope in the realm configuration files as code. Provide a Keycloak Admin API migration script (`scripts/keycloak/remove-service-account-mappers.sh`) to delete the mappers from running Keycloak instances on `preview`, `dev`, `tst`, and `acc`.
- **Pros**: Clean, declarative, and centralized ($O(1)$ change per realm); zero changes required in application code (`KeycloakSystemProvisioner`); ensures all current and future service account tokens automatically conform to privacy requirements; eliminates GDPR/AVG violation by design.
- **Cons**: Requires synchronization across all environment realm JSON files and running Keycloak instances.

### Option 3: Delete the `service_account` client scope entirely
- **Description**: Completely delete the `service_account` client scope from the `asr-participant` realm.
- **Pros**: Completely removes the entity.
- **Cons**: Keycloak internal client creation routines expect the `service_account` scope when `serviceAccountsEnabled: true` is set; removing the scope entirely can cause unexpected errors during client creation or realm export/import.

## Decision Outcome

**Chosen option**: Option 2 — Remove default protocol mappers from the `service_account` client scope.

The Core contract is to retain the `service_account` scope while removing its default `Client Host`, `Client ID` and
`Client IP Address` protocol mappers, so service-account tokens do not carry `clientHost`, `client_id` or
`clientAddress` from those mappers. The association's realm files, importer and environment rollout below are examples of how
this contract is applied in that deployment, not requirements for every adopter.

### Rationale
- **Privacy by Design (AVG/GDPR O11)**: Token claims must be intentionally designed, not inherited from Keycloak defaults. Caller IP addresses offer no security without proof-of-possession (DPoP/mTLS) and leak personal/network metadata.
- **Token Minimalism**: Standard OIDC claims (`iss`, `sub`, `azp`, `exp`, `iat`, `jti`, `typ`, `scope`, `acr`) along with association domain claims (`legal_identifiers`) are sufficient for downstream data providers. `client_id` is redundant with `azp`.
- **Low Operational Risk**: Verified that downstream data consumers and demo applications (such as `visibility-dashboard`) do not rely on `clientAddress`, `clientHost`, or `client_id`.

### Consequences
- **Positive**:
  - Eliminates personal data exposure (caller IP) in bearer tokens across all environments.
  - Reduces token payload size and header overhead for inter-service API calls.
  - Preserves standard OIDC token verification semantics for data providers without requiring schema adjustments.
  - Zero application code churn in `asr-service`.
- **Negative**:
  - Requires executing the migration script on existing deployed Keycloak instances.
- **Neutral**:
  - The association's integration guide for connecting a system never documented `client_id`, `clientHost` or `clientAddress`: its claims table lists `iss`, `exp`, `iat`, `jti`, `typ`, `azp`, `scope` and `legal_identifiers`, and names `azp` as the claim that ties a call to one system. A provider that followed it relied on none of the removed claims. Its advice to ignore claims it does not know covers claims being added, not removed.

## Implementation Plan

The following phases describe the association's implementation and rollout; the Core contract above is independent of the
deployment's realm files, importer and environment names.

1. **Phase 1 (Realm JSONs)**: Remove the 3 protocol mappers from `service_account` client scope across `asr-service/src/dev-services/keycloak/asr-participant-realm.json` and all environment templates in `infrastructure/azure-cluster/`, leaving `"protocolMappers": []` rather than no key: an importer that merges into an existing realm (keycloak-config-cli, per the association's own realm-configuration decision) reads a missing key as "keep what is there", and an empty list as "none".
2. **Phase 2 (Automated Tests)**: Update `KeycloakSystemProvisionerIT` to assert the absence of `clientHost`, `clientAddress`, and `client_id` in minted tokens; `ServiceAccountMappersRealmFilesTest` keeps every realm file free of the 3 mappers, and `ServiceAccountMappersRemovalScriptIT` runs the migration script against a real Keycloak.
3. **Phase 3 (Live Migration)**: Run `scripts/keycloak/remove-service-account-mappers.sh --apply` against `preview`, `dev`, `tst`, and `acc` environments.

## Related Documents

- [ADR-00006: Token Claim Composition for Participant Context](../00006-token-claim-composition.md)
- [TDR-CORE-0039: Keycloak Client and Organization Attributes for legal_identifiers Claim](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)
- Association implementation example: the association's own decision that Keycloak realms are configured by keycloak-config-cli
- Association developer guide: the association's guide to connecting a system to its Association Register

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-11-16 | Proposed | Initial decision record for removing default service account mappers |
| 2026-12-07 | Proposed | Clarified the Core token privacy contract and identified the association's implementation and rollout details as examples; no behavior change. |
| 2026-12-08 | Proposed | Updated the link to the relocated association integration guide; no decision change. |
