package org.bdinetwork.asr.governance.internal.persistence;

import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.governance.entity.TermsAndConditions;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [TermsAndConditions] versions, keyed by UUID.
@ApplicationScoped
public class TermsAndConditionsRepository implements PanacheRepositoryBase<TermsAndConditions, UUID> {

    /**
     * Returns the current active version of the Terms and Conditions.
     * @param locale the desired locale.
     * @return the current active version of Terms and Conditions for the given locale, if any.
     */
    public Optional<TermsAndConditions> findCurrent(String locale) {
        return find("locale = ?1 and isCurrent = true and deleted = false", locale).singleResultOptional();
    }

    /**
     * Returns whether a non-deleted version already carries this exact (version, locale) pair.
     * @param version the version string to look up.
     * @param locale the locale to look up.
     * @return true when such a row exists.
     */
    public boolean existsByVersionAndLocale(String version, String locale) {
        return count("version = ?1 and locale = ?2 and deleted = false", version, locale) > 0;
    }
}
