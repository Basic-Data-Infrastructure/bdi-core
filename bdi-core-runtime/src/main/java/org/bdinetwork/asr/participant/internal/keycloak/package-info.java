/// Hidden Keycloak adapter of the participant module: the live
/// [org.bdinetwork.asr.participant.ParticipantOrganizations] implementation over the Keycloak Organizations Admin API.
/// Sibling modules use the seam in `org.bdinetwork.asr.participant` instead of reaching here. Non-null by default
/// (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.participant.internal.keycloak;

import org.jspecify.annotations.NullMarked;
