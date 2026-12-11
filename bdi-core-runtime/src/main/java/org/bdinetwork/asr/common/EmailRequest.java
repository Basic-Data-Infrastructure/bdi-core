package org.bdinetwork.asr.common;

import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/// An email to deliver through [EmailProvider], rendered from a template.
///
/// @param data   the values the template is rendered with
/// @param locale the recipient's preferred locale for subject and body, null when unknown
public record EmailRequest(
        String to,
        String subject,
        String templateId,
        Map<String, Object> data,
        @Nullable Locale locale) {

    public EmailRequest(String to, String subject, String templateId, Map<String, Object> data) {
        this(to, subject, templateId, data, null);
    }
}
