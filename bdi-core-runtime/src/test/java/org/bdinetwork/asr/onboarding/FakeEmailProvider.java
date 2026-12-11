package org.bdinetwork.asr.onboarding;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.EmailProvider;
import org.bdinetwork.asr.common.EmailRequest;

import io.quarkus.test.Mock;

/// A test double for [EmailProvider] that records every request instead of sending it. A recipient registered with
/// [#failSendsTo] makes [#send] throw instead, so a test can drive a failed delivery.
@Mock
@ApplicationScoped
public class FakeEmailProvider implements EmailProvider {
    private final List<EmailRequest> sentRequests = new ArrayList<>();
    private final Set<String> failingRecipients = new HashSet<>();

    @Override
    public synchronized void send(EmailRequest request) {
        if (failingRecipients.contains(request.to())) {
            throw new IllegalStateException("Simulated SMTP failure for " + request.to());
        }
        sentRequests.add(request);
    }

    public synchronized List<EmailRequest> getSentRequests() {
        return new ArrayList<>(sentRequests);
    }

    /// The requests sent to `recipient`, in send order — isolates one test's mail from the asynchronous status mails
    /// other tests leave behind.
    public synchronized List<EmailRequest> sentTo(String recipient) {
        return sentRequests.stream().filter(request -> request.to().equals(recipient)).toList();
    }

    /// Makes every later send to `recipient` fail, until [#clear].
    public synchronized void failSendsTo(String recipient) {
        failingRecipients.add(recipient);
    }

    public synchronized void clear() {
        sentRequests.clear();
        failingRecipients.clear();
    }
}
