package org.bdinetwork.asr.participant.internal.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// A contact person of a legal entity: either account-backed or free (TDR-CORE-0084).
///
/// An account-backed contact carries [#keycloakUserId] and no [#fullName] or [#email]: those are read from Keycloak on
/// every use, never copied. A free contact has no user id and stores its own name and e-mail. [#phone] and
/// [#otherContact] are stored for both kinds. The `contact` table's check constraints refuse any other shape.
@Entity
@Table(name = "contact")
public class Contact extends MetaEntity {

    public enum ContactType {
        Primary, Billing, Technical, Other
    }

    @Id
    @GeneratedValue
    @Column(name = "contact_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "legal_entity_id", nullable = false)
    public LegalEntity legalEntity;

    @Enumerated(EnumType.STRING)
    @Column(name = "contact_type", nullable = false)
    public ContactType contactType;

    /// The Keycloak user this contact refers to, or null for a free contact.
    @Column(name = "keycloak_user_id")
    public @Nullable UUID keycloakUserId;

    @Column(name = "other_contact")
    public @Nullable String otherContact;

    @Column(name = "full_name")
    public @Nullable String fullName;

    @Column(name = "email")
    public @Nullable String email;

    @Column(name = "phone")
    public @Nullable String phone;
}
