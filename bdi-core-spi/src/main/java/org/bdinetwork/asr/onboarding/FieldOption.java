package org.bdinetwork.asr.onboarding;

import org.jspecify.annotations.Nullable;

/// One selectable value of an intake field: the value the provider accepts back in an intake body, the label the
/// applicant reads, and the code the value is written as inside a minted identifier, when it has one.
///
/// @apiNote The label is display only. A provider that decorates its label — a prefix, a code, a translation — still
///          accepts the bare value, because that is what the intake body carries.
/// @apiNote The code lets a client read a stored identifier back into the option it was minted from: a German EUID
///          `DEK1101R.HRB12345` carries the court only as its BRIS code `K1101R`, never as the court name the field
///          takes. It is null for an option that leaves no mark in an identifier.
public record FieldOption(String value, String label, @Nullable String code) {
}
