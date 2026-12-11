package org.bdinetwork.asr.common;

import java.util.Map;
import java.util.regex.Pattern;

/// Mints a self-describing [IdentifierUri] from a raw, country-native value. A scheme with a registered
/// [Normaliser] has it applied first; any other scheme falls through to [Normaliser#IDENTITY], which keeps the value as
/// assembled, punctuation included — the `.` separator in a BDI EUID value survives.
///
/// @apiNote A small interface plus a registry-backed [#defaults] implementation, so a later phase can contribute
///          per-scheme normalisation rules without touching callers. The scheme-to-normaliser mapping is data, not code.
///          Parsing a value that is already a canonical URI is [IdentifierUri#of(String)].
/// @implSpec Strip every line break from the raw value, then apply the scheme's [Normaliser] before calling the
///           [IdentifierUri] constructor, which strips surrounding whitespace and rejects whitespace or `:` inside
///           the value.
public interface SchemeMint {

    /// Mints a canonical [IdentifierUri] from a raw country-native value, without its line breaks. Every scheme yields
    /// a URI, a registered one through its [Normaliser] and any other through [Normaliser#IDENTITY].
    ///
    /// @param scheme   the scheme that owns the identifier, and selects the normaliser
    /// @param rawValue the raw value as submitted at intake, e.g. `0439.291.125`
    /// @throws IllegalArgumentException when the normalised value is empty, contains whitespace, or contains `:`
    IdentifierUri mint(SchemeUri scheme, String rawValue);

    /// Returns the built-in normalisation registry.
    ///
    /// @apiNote [Normaliser#STRIP_SEPARATORS] is registered for `urn:iso6523:0106` (KvK), `urn:iso6523:0208` (KBO/BCE),
    ///          `urn:bdi:legal-id:rsin` and `urn:bdi:legal-id:vat`. RSIN sits under a BDI-owned scheme because ISO 6523
    ///          has no ICD for a bare RSIN — `0190` identifies the derived OIN; see
    ///          `docs/ai/research/kvk-api-research.md`. A VAT number renders without the register's dot grouping, so
    ///          dotted input is stripped on mint. Every other scheme, `urn:bdi:legal-id:euid` among them, uses
    ///          [Normaliser#IDENTITY].
    static SchemeMint defaults() {
        return new RegistrySchemeMint(Map.of(new SchemeUri("urn:iso6523:0106"), Normaliser.STRIP_SEPARATORS,
                new SchemeUri("urn:iso6523:0208"), Normaliser.STRIP_SEPARATORS, new SchemeUri("urn:bdi:legal-id:rsin"),
                Normaliser.STRIP_SEPARATORS, new SchemeUri("urn:bdi:legal-id:vat"), Normaliser.STRIP_SEPARATORS));
    }

    /// A [SchemeMint] backed by a scheme-to-[Normaliser] map, with [Normaliser#IDENTITY] for unregistered schemes.
    record RegistrySchemeMint(Map<SchemeUri, Normaliser> normalisers) implements SchemeMint {

        /// Every line break kind `\R` matches, the Unicode separators among them, which `\s` misses.
        private static final Pattern LINE_BREAK = Pattern.compile("\\R");

        public RegistrySchemeMint {
            normalisers = Map.copyOf(normalisers);
        }

        @Override
        public IdentifierUri mint(SchemeUri scheme, String rawValue) {
            var normaliser = normalisers.getOrDefault(scheme, Normaliser.IDENTITY);
            var canonicalValue = normaliser.normalize(LINE_BREAK.matcher(rawValue).replaceAll(""));
            return new IdentifierUri(scheme, canonicalValue);
        }
    }
}
