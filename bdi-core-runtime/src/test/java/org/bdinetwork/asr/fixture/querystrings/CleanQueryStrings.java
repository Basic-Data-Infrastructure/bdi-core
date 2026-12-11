package org.bdinetwork.asr.fixture.querystrings;

/// Negative-test control for [org.bdinetwork.asr.ModuleBoundaryTest]'s query-string guard: a query string of the same
/// syntactic shape as [OffendingQueryStrings] — it is just as query-like, carrying `select`/`from`/`where` — but it
/// names only its own module's identifiers, never another module's entity. Proves the guard does not flag every query
/// string, only ones naming a foreign entity.
public class CleanQueryStrings {

    static final String QUERY = "select e from Evidence e where e.legalEntityIdentifier in ?1 and e.type in ?2 order"
            + " by e.createdAt desc";
}
