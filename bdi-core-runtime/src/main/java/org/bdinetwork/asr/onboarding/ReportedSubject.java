package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.jspecify.annotations.Nullable;

/// The company an external source says a looked-up identifier belongs to, as that source reported it. The guards
/// compare it with the request before the identifier may be written.
///
/// @param country the ISO 3166-1 alpha-2 country the source places the company in, or null when it reported none
/// @param names   the company's registered names, legal name first; empty when the source reported none
public record ReportedSubject(@Nullable String country, List<String> names) {

    public ReportedSubject {
        names = List.copyOf(names);
    }
}
