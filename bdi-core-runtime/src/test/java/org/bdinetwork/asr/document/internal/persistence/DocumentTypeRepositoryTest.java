package org.bdinetwork.asr.document.internal.persistence;

import jakarta.inject.Inject;

import org.bdinetwork.asr.document.ExpiryPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves that the database-driven document types and attestation rules (TDR-CORE-0102) are loaded from seeds and
/// support dynamic configuration and querying.
@QuarkusTest
@Tag("requires-database")
class DocumentTypeRepositoryTest {

    @Inject
    DocumentTypeRepository documentTypeRepository;

    @Inject
    DocumentTypeAttestationRepository attestationRepository;

    @Test
    @DisplayName("seeded standard document types are active and present")
    void seededDocumentTypes_areActive() {
        var activeTypes = documentTypeRepository.listActive();
        var codes = activeTypes.stream().map(type -> type.code).toList();

        assertThat(codes).contains(
                "RegistryExtract",
                "OrganisationProof",
                "IdentityProof",
                "SigningAuthorityProof",
                "ContractAcceptance",
                "TermsAndConditions");
    }

    @Test
    @DisplayName("findByCode returns document type regardless of active status")
    void findByCode_returnsDocumentType() {
        var active = documentTypeRepository.findByCode("RegistryExtract");
        assertThat(active).isPresent();
        assertThat(active.get().code).isEqualTo("RegistryExtract");

        var nonExistent = documentTypeRepository.findByCode("NonExistentCode");
        assertThat(nonExistent).isEmpty();
    }

    @Test
    @DisplayName("seeded attestation mappings map document types to target attributes")
    void seededAttestationMappings_mapToTargetAttributes() {
        var orgRules = attestationRepository.listByDocumentTypeCode("OrganisationProof");
        assertThat(orgRules).extracting(r -> r.attestationType).contains("present", "active");
        assertThat(orgRules).allMatch(r -> "ORGANISATION".equals(r.targetAttribute));

        var idRules = attestationRepository.listByDocumentTypeCode("IdentityProof");
        assertThat(idRules).extracting(r -> r.attestationType).containsExactly("identity");
        assertThat(idRules).allMatch(r -> "IDENTITY".equals(r.targetAttribute));

        var signingRules = attestationRepository.listByDocumentTypeCode("SigningAuthorityProof");
        assertThat(signingRules).extracting(r -> r.attestationType).containsExactly("signatory");
        assertThat(signingRules).allMatch(r -> "SIGNING_AUTHORITY".equals(r.targetAttribute));
    }

    @Test
    @DisplayName("custom document type and attestations can be persisted and retrieved")
    void customDocumentTypeAndAttestation_canBePersisted() {
        var customCode = "CustomCertProof";

        QuarkusTransaction.requiringNew().run(() -> {
            var docType = new DocumentType();
            docType.code = customCode;
            docType.name = "Custom Certification Proof";
            docType.expiryPolicy = ExpiryPolicy.OPTIONAL;
            docType.active = true;
            docType.sortOrder = 99;
            documentTypeRepository.persist(docType);

            var attestation = new DocumentTypeAttestation();
            attestation.documentType = docType;
            attestation.attestationType = "certified";
            attestation.targetAttribute = "CERTIFICATE";
            attestationRepository.persist(attestation);
        });

        var loaded = QuarkusTransaction.requiringNew().call(() -> documentTypeRepository.findActiveByCode(customCode));
        assertThat(loaded).isPresent();
        assertThat(loaded.get().name).isEqualTo("Custom Certification Proof");
        assertThat(loaded.get().expiryPolicy).isEqualTo(ExpiryPolicy.OPTIONAL);

        var loadedRules = QuarkusTransaction.requiringNew()
                .call(() -> attestationRepository.listByDocumentTypeCode(customCode));
        assertThat(loadedRules).hasSize(1);
        assertThat(loadedRules.get(0).attestationType).isEqualTo("certified");
        assertThat(loadedRules.get(0).targetAttribute).isEqualTo("CERTIFICATE");
    }
}
