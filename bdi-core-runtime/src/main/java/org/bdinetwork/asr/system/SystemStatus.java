package org.bdinetwork.asr.system;

/// A [System]'s standing as read from its Keycloak client: archived wins over suspended, which wins over active.
public enum SystemStatus {
    /// The client exists and is enabled; the system can obtain tokens.
    ACTIVE,
    /// The client is disabled; the system cannot obtain tokens until it is unsuspended.
    SUSPENDED,
    /// The client is gone; the system can never obtain tokens again.
    ARCHIVED
}
