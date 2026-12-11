/// Published persistence types of the governance module: [org.bdinetwork.asr.governance.entity.TermsAndConditions] and
/// [org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature], which sibling modules may hold `@ManyToOne`
/// associations to and read, such as onboarding's signed-attribute evidence. The repositories stay in
/// `internal.persistence`, and every write goes through the
/// [org.bdinetwork.asr.governance.TermsAndConditionsService] seam. Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.governance.entity;

import org.jspecify.annotations.NullMarked;
