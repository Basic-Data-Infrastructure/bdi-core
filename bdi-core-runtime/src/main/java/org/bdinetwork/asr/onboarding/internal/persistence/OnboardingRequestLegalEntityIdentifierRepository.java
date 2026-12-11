package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestLegalEntityIdentifier;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [OnboardingRequestLegalEntityIdentifier] join rows.
@ApplicationScoped
public class OnboardingRequestLegalEntityIdentifierRepository
        implements
        PanacheRepositoryBase<OnboardingRequestLegalEntityIdentifier, UUID> {

    /// The requests holding an identifier with this exact URI, reached through the join instead of
    /// [org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier#onboardingRequest]. Deliberately as unfiltered as the
    /// read it replaces: it applies no open/non-deleted filtering on the returned requests, since that judgment belongs
    /// to the caller (see [org.bdinetwork.asr.onboarding.internal.OpenRequestDuplicates]), not this read.
    public List<OnboardingRequest> requestsHolding(IdentifierUri identifierUri) {
        return find("legalEntityIdentifier.identifierUri", identifierUri).stream().map(j -> j.onboardingRequest)
                .distinct().toList();
    }
}
