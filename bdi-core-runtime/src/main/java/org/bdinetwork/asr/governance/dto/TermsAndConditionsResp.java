package org.bdinetwork.asr.governance.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.governance.entity.TermsAndConditions;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/// A response body for one version of the Terms and Conditions, with the file name of its PDF document.
@Schema(name = "TermsAndConditionsResp", description = "A version of the Terms and Conditions.")
public record TermsAndConditionsResp(
        @Schema(description = "The stable identifier of this T&C version.") UUID id,
        @Schema(description = "The version string (e.g., '1.0.0').") String version,
        @Schema(description = "The locale of this T&C version.") String locale,
        @Schema(description = "Whether this is the current active version for new acceptances.") boolean isCurrent,
        @Schema(description = "The ID of the PDF document containing the full text.") UUID documentId,
        @Schema(description = "The original name of the PDF file.") String fileName,
        @Schema(description = "When this T&C version was created.") Instant createdAt) {
    public static TermsAndConditionsResp from(TermsAndConditions tc, String fileName) {
        return new TermsAndConditionsResp(tc.id, tc.version, tc.locale, tc.isCurrent, tc.documentId, fileName,
                tc.createdAt);
    }
}
