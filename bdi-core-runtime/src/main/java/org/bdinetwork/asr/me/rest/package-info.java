/// HTTP boundary of the current-user module: profile operations the logged-in user performs on their own account.
/// ADR-00027 — asr-service is the only component that talks to Keycloak, so the BFF relays these calls rather than
/// holding an admin client of its own. Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.me.rest;

import org.jspecify.annotations.NullMarked;
