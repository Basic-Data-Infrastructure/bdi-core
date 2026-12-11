package org.bdinetwork.asr.governance.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [TermsAndConditionsSignature] rows, keyed by UUID.
@ApplicationScoped
public class TermsAndConditionsSignatureRepository implements PanacheRepositoryBase<TermsAndConditionsSignature, UUID> {
}
