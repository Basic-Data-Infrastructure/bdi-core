package org.bdinetwork.asr.document;

/// Standard baseline document type codes seeded in the database (`document_type` table) (TDR-CORE-0102).
///
/// ## Database Source of Truth
/// The database (`document_type` table and `org.bdinetwork.asr.document.internal.persistence.DocumentType` entity) is
/// the runtime authority for all document types, their expiry policies, active flags, sort order, and attestation
/// emission mappings.
///
/// ## Purpose of this Catalog
/// This class exposes compile-time constants for the baseline standard document types seeded by the core framework
/// migration. Core services, marketplace modules, and onboarding plugins reference these well-known constants to avoid
/// loose string literals and ensure compile-time consistency across ingestion guards, authorization checks, and evidence
/// services.
///
/// Custom or association-specific document types may be configured dynamically in the database without requiring changes
/// or additions to this class.
public final class DocumentTypes {

    private DocumentTypes() {
    }

    /// The text of a version of the Terms and Conditions contract.
    public static final String TERMS_AND_CONDITIONS = "TermsAndConditions";

    /// A signed acceptance of the consortium contract conditions.
    public static final String CONTRACT_ACCEPTANCE = "ContractAcceptance";

    /// An extract from a business register (e.g., KvK, Handelsregister), proving a legal-entity identifier.
    public static final String REGISTRY_EXTRACT = "RegistryExtract";

    /// Proof of organisation existence and operational status.
    public static final String ORGANISATION_PROOF = "OrganisationProof";

    /// Proof of natural person identity.
    public static final String IDENTITY_PROOF = "IdentityProof";

    /// Proof of legal signing authority for an organisation.
    public static final String SIGNING_AUTHORITY_PROOF = "SigningAuthorityProof";
}
