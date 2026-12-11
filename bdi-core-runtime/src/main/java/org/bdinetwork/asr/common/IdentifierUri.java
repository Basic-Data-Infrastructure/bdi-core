package org.bdinetwork.asr.common;

import java.util.regex.Pattern;

/// A self-describing business register identifier — a [SchemeUri] plus its value, e.g. `urn:iso6523:0106:68750110` (a
/// KvK number) or `urn:bdi:legal-id:vat:NL861785721B01` (a VAT number). One such URI denotes one legal entity. The
/// scheme part is lowercased by [SchemeUri]; the value keeps its casing and loses only surrounding whitespace.
public record IdentifierUri(SchemeUri scheme, String value) {

    private static final Pattern VALUE_GRAMMAR = Pattern.compile("[^:\\s]+");

    public IdentifierUri {
        value = value.strip();
        if (!VALUE_GRAMMAR.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "Not a valid identifier value: \"" + value + "\" (must be non-empty, without whitespace or \":\")");
        }
    }

    /// Parses a full identifier URI such as `urn:iso6523:0106:68750110`.
    ///
    /// @throws IllegalArgumentException if `raw` does not consist of a valid scheme URI followed by `:` and a value
    public static IdentifierUri of(String raw) {
        var stripped = raw.strip();
        int schemeEnd = stripped.lastIndexOf(':');
        if (schemeEnd < 0) {
            throw new IllegalArgumentException("Not a valid identifier URI: \"" + stripped + "\"");
        }
        return new IdentifierUri(new SchemeUri(stripped.substring(0, schemeEnd)), stripped.substring(schemeEnd + 1));
    }

    /// Returns the full URI, scheme and value joined by `:`, e.g. `urn:iso6523:0106:68750110`.
    public String uri() {
        return scheme.value() + ":" + value;
    }

    @Override
    public String toString() {
        return uri();
    }
}
