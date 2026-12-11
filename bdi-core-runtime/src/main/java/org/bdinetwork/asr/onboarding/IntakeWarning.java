package org.bdinetwork.asr.onboarding;

/// A soft business rule that fired at intake: the request was still created, and whoever filed it should be told.
///
/// @param key     the translation key naming the rule, so a caller can tell one warning from another without parsing
///                `message`
/// @param message the rule's English sentence
public record IntakeWarning(String key, String message) {
}
