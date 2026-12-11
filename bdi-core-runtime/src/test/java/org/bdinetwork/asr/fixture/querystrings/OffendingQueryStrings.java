package org.bdinetwork.asr.fixture.querystrings;

/// Negative-test fixture for [org.bdinetwork.asr.ModuleBoundaryTest]'s query-string guard: a production-shaped class
/// holding a JPQL string, built by concatenation across two literals the way a real find/createQuery call is, that names
/// another module's entity by simple name inside a `from` clause split across the concatenation boundary. Lives under
/// the test tree, so it is never itself picked up by the guard's production-source scan — the guard's self-test feeds
/// this file's own text to the scanning function directly instead, proving the rule can fail before it is trusted
/// to pass.
public class OffendingQueryStrings {

    static final String QUERY = "legalEntityIdentifier in (select j.legalEntityIdentifier from"
            + " FixtureOtherModuleEntity j where j.owner.id = ?1) and type in ?2 order by createdAt desc";
}
