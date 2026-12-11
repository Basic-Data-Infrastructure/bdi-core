/// Hidden implementation of the participant module: how an admission builds the Participant and its Legal Entity, and
/// gives it the request's attributes to hold. Sibling modules use the seam in `org.bdinetwork.asr.participant` instead
/// of reaching here. Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.participant.internal;

import org.jspecify.annotations.NullMarked;
