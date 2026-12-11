package org.bdinetwork.asr.common;

import java.util.Map;
import java.util.Optional;

/// Renders an [IdentifierUri] as a human-readable label, keyed by its [SchemeUri]: `urn:iso6523:0106:68750110` becomes
/// `KvK 68750110`. A label is lossy and belongs to presentation; the [IdentifierUri] stays the canonical form.
///
/// @apiNote A small interface plus a registry-backed [#defaults] implementation, so a later phase can contribute
///          per-scheme labels without touching callers. The scheme-to-prefix mapping is data, not code.
public interface SchemeDisplay {

    /// Returns the display label for a stored business register identifier. Every identifier yields a label.
    ///
    /// @return the scheme's registered prefix followed by the identifier value, or the bare self-describing URI when the
    ///         scheme has no registered prefix
    String label(IdentifierUri identifier);

    /// Returns the prefix a scheme's labels start with, `KBO` for `urn:iso6523:0208`, so a caller can label a value as
    /// the user typed it rather than as stored.
    ///
    /// @return the registered prefix, or empty when the scheme has none
    Optional<String> prefix(SchemeUri scheme);

    /// Returns the built-in display registry, covering every business register identifier scheme the ASR mints or
    /// enriches (ADR-00011): KvK, KBO, EUID (also the representation for German Handelsregister entries, which have no
    /// scheme of their own by design), LEI, EORI, VAT and RSIN.
    static SchemeDisplay defaults() {
        return new RegistrySchemeDisplay(Map.of(
                new SchemeUri("urn:iso6523:0106"), "KvK",
                new SchemeUri("urn:iso6523:0208"), "KBO",
                new SchemeUri("urn:bdi:legal-id:euid"), "EUID",
                new SchemeUri("urn:iso6523:0199"), "LEI",
                new SchemeUri("urn:bdi:legal-id:eori"), "EORI",
                new SchemeUri("urn:bdi:legal-id:vat"), "VAT",
                new SchemeUri("urn:bdi:legal-id:rsin"), "RSIN"));
    }

    /// A [SchemeDisplay] backed by a scheme-to-prefix map, labelling an unregistered scheme with its bare URI.
    record RegistrySchemeDisplay(Map<SchemeUri, String> prefixes) implements SchemeDisplay {

        public RegistrySchemeDisplay {
            prefixes = Map.copyOf(prefixes);
        }

        @Override
        public String label(IdentifierUri identifier) {
            return prefix(identifier.scheme()).map(prefix -> prefix + " " + identifier.value())
                    .orElseGet(identifier::uri);
        }

        @Override
        public Optional<String> prefix(SchemeUri scheme) {
            return Optional.ofNullable(prefixes.get(scheme));
        }
    }
}
