package org.bdinetwork.asr.common;

import jakarta.enterprise.context.ApplicationScoped;

import org.jboss.logging.Logger;

import io.quarkus.arc.DefaultBean;

/// The [EmailProvider] Core falls back to when no mail plugin is installed: it logs that a mail was due and sends
/// nothing. Any plugin bean implementing [EmailProvider] replaces it, because it is a `@DefaultBean`.
///
/// @implNote Logs the template id and the recipient domain only: a recipient address is personal data.
@ApplicationScoped
@DefaultBean
public class LoggingEmailProvider implements EmailProvider {

    private static final Logger LOG = Logger.getLogger(LoggingEmailProvider.class);

    @Override
    public void send(EmailRequest request) {
        LOG.infof("No email plugin installed: not sending template %s to a recipient at %s", request.templateId(),
                domainOf(request.to()));
    }

    private static String domainOf(String address) {
        int at = address.lastIndexOf('@');
        return at < 0 ? "an unknown domain" : address.substring(at + 1);
    }
}
