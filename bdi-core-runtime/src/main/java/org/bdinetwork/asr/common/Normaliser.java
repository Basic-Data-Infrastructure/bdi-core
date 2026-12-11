package org.bdinetwork.asr.common;

/// A normalisation strategy for a raw, country-native identifier value, applied before it is wrapped as an
/// [IdentifierUri].
///
/// @apiNote Each [SchemeUri] is bound to one of these constants in [SchemeMint#defaults()], so a scheme's normalisation
///          is registered data rather than a per-country branch.
public enum Normaliser {

    /// Strips every non-alphanumeric character from the raw value, yielding a digits-only canonical value. Applied to
    /// ISO 6523 schemes whose country-native notation uses separators: KBO/BCE 0208 (`0439.291.125` → `0439291125`) and
    /// KvK 0106 (`687 501 10` → `68750110`).
    STRIP_SEPARATORS {
        @Override
        public String normalize(String rawValue) {
            return rawValue.replaceAll("[^A-Za-z0-9]", "");
        }
    },

    /// Passes the raw value through unchanged, leaving leading and trailing whitespace to the
    /// [IdentifierUri] constructor. Applied to schemes whose canonical value keeps its punctuation, such as the BDI EUID
    /// scheme (`DEK1101R.HRB12345`).
    IDENTITY {
        @Override
        public String normalize(String rawValue) {
            return rawValue;
        }
    };

    /// Normalises a raw country-native identifier value to the canonical form expected by [IdentifierUri].
    ///
    /// @param rawValue the value as submitted at intake, e.g. `0439.291.125`
    public abstract String normalize(String rawValue);
}
