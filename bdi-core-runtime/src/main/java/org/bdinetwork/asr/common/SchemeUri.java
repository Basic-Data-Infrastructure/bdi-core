package org.bdinetwork.asr.common;

import java.util.Locale;
import java.util.regex.Pattern;

/// The name of an identifier scheme, in one of two namespaces. The constructor strips whitespace, lowercases the value,
/// and rejects anything outside the grammar below.
///
/// - ISO 6523-anchored: `urn:iso6523:<icd>` with a four-digit ICD code, e.g. `urn:iso6523:0106` (KvK)
/// - BDI fallback for schemes that have no ICD code: `urn:bdi:legal-id:<token>`, e.g. `urn:bdi:legal-id:eori`
///
/// @apiNote The grammar is the whole check: individual ICD codes and fallback tokens stay data, registered in
///          [SchemeMint], so adding a scheme takes no change here.
public record SchemeUri(String value) {

    private static final Pattern GRAMMAR = Pattern
            .compile("urn:iso6523:[0-9]{4}|urn:bdi:legal-id:[a-z0-9]+(?:-[a-z0-9]+)*");

    public SchemeUri {
        value = value.strip().toLowerCase(Locale.ROOT);
        if (!GRAMMAR.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a valid scheme URI: \"" + value
                    + "\" (expected urn:iso6523:<four-digit ICD> or urn:bdi:legal-id:<token>)");
        }
    }

    /// Returns the bare URI, e.g. `urn:iso6523:0106`.
    @Override
    public String toString() {
        return value;
    }
}
