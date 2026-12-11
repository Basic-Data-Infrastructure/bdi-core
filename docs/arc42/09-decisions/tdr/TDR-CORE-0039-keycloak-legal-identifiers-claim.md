---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0039: Access Token Design and Keycloak Mapping for legal_identifiers Claim

## Context

The Association Register (ASR) is the authoritative source for a participant's business identifiers (e.g., KVK, EUID).
To support access decisions in federated dataspaces, access tokens must include a custom claim `legal_identifiers` containing an array of the participant's verified identifiers.
This claim should be present in both Machine-to-Machine (M2M) tokens (where the client is the principal) and User tokens (where a person belongs to a participant organization).
The claim should only be included if the `legal_identifiers` scope is requested.

## Decision

### Token Design

Access tokens will include one custom claim, `legal_identifiers`, along with the default Keycloak claims `exp`, `iat`, `jti`, `iss`, `typ`, `azp`, `scope`, and for (browser) users `sid`. Each of these default claims is inherited from the specification of either JWT, OpenID Connect, or OAuth2.0. Some clients might include more claims.

#### Minimal Examples

**Client’s Access Token example:**

```json
{
  "exp": 1785999432,
  "iat": 1785998832,
  "jti": "trrtcc:107def32-8560-eab0-d052-85ba484e45f2",
  "iss": "http://localhost:8888/realms/quarkus",
  "typ": "Bearer",
  "azp": "dhl-cda",
  "scope": "legal_identifiers",
  "legal_identifiers": [
    "urn:iso6523:0106:68750110",
    "urn:bdi:legal-id:euid:NLNHR.68750110"
  ]
}
```

**User’s Access Token example:**

```json
{
  "exp": 1785999326,
  "iat": 1785998726,
  "jti": "onrtro:7f6dc9b1-ddf2-e51b-4398-dac5af4748e1",
  "iss": "http://localhost:8888/realms/quarkus",
  "typ": "Bearer",
  "azp": "quarkus-app",
  "sid": "Mxhc6b__CkUHFqPILCSmzoLB",
  "scope": "legal_identifiers",
  "legal_identifiers": [
    "urn:iso6523:0106:12345678",
    "urn:bdi:legal-id:euid:NLNHR.12345678"
  ]
}
```

### Identifying the Participant

To be identifiable as a participant, the calling client must include the scope `legal_identifiers` with its authentication. Without it, the attribute `legal_identifiers` will not be included in the token.

The array `legal_identifiers` is a list of the URNs corresponding to the legal schemes validated for the calling company (e.g. `kvk`, `bpo`, `euid`).

A resource server that wants to base its access decision on, for instance, KvK numbers could maintain a list of accepted identifier values and check these against `legal_identifiers`.

### Keycloak Configuration

1.  **Store verified identifiers in Keycloak**:
    - For **Systems (M2M)**: Store as a JSON array string in the `legal_identifiers` client attribute.
    - For **Participants (Organizations)**: Store as a multi-valued attribute `legal_identifiers` in the Keycloak Organization.
2.  **Configure a Shared Client Scope `legal_identifiers` in Keycloak**:
    - The scope will be added to the realm configuration.
    - It includes two protocol mappers:
        1.  `legal_identifiers (client)`: An `oidc-usermodel-attribute-mapper` (or equivalent for clients) that maps the client's `legal_identifiers` attribute to the `legal_identifiers` token claim.
        2.  `legal_identifiers (org)`: An `oidc-organization-membership-mapper` (or equivalent organization attribute mapper) that maps the organization's `legal_identifiers` attribute to the `legal_identifiers` token claim.
    - Both mappers are configured with `Claim JSON Type: JSON` and `Multivalued: true`.
3.  **Synchronize identifiers during provisioning**:
    - Update `SystemProvisioner.createClient` to accept a list of identifier URIs.
    - Update `ParticipantOrganizations.createOrganization` to accept a list of identifier URIs.
    - Only identifiers with `Status.Verified` are copied from the ASR model to Keycloak.

## Consequences

- **Positive**:
    - Predictable claim path for all token types (M2M and User).
    - No custom Keycloak SPI code required; relies on standard protocol mappers.
    - Follows the separation of concerns: ASR is the authority, Keycloak is the issuer.
- **Negative**:
    - Identifiers must be synchronized to Keycloak during provisioning.
    - Token size increases slightly with the additional claim.
