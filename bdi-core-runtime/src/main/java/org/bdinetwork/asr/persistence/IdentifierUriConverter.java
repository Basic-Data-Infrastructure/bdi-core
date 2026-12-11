package org.bdinetwork.asr.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import org.bdinetwork.asr.common.IdentifierUri;
import org.jspecify.annotations.Nullable;

/// Maps [IdentifierUri] to its full URI string in the database (`identifier_uri` columns stay plain `varchar`).
/// Auto-applied to every entity attribute of type [IdentifierUri]; reading re-parses, so a row that violates the URI
/// grammar fails fast instead of leaking into the domain.
@Converter(autoApply = true)
public class IdentifierUriConverter implements AttributeConverter<IdentifierUri, String> {

    @Override
    public @Nullable String convertToDatabaseColumn(@Nullable IdentifierUri attribute) {
        return attribute == null ? null : attribute.uri();
    }

    @Override
    public @Nullable IdentifierUri convertToEntityAttribute(@Nullable String dbData) {
        return dbData == null ? null : IdentifierUri.of(dbData);
    }
}
