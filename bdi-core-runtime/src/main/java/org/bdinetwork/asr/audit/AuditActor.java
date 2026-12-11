package org.bdinetwork.asr.audit;

import org.jspecify.annotations.Nullable;

/// An audit actor with the role they acted under, captured by [AuditRecorder#captureActor] on the acting request's
/// thread so that [AuditRecorder#recordAs] can attribute an entry written later from a thread without that request's
/// identity.
///
/// @param sub  the acting principal's Keycloak `sub`, or null for an anonymous action
/// @param role the role the actor acted under, or null when none could be read on the acting request
public record AuditActor(@Nullable String sub, @Nullable String role) {
}
