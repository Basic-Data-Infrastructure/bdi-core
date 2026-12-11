package org.bdinetwork.asr.common;

/// A transport that delivers the core's outgoing email.
public interface EmailProvider {

    /// Renders the template named by the request and sends the result to its recipient.
    void send(EmailRequest request);
}
