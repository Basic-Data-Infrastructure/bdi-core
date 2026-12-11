package org.bdinetwork.portal.bff;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

import org.jboss.logging.Logger;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;

/// Dev mode only: refuses to start a portal before asr-service.
///
/// asr-service's Compose Dev Service is the only publisher of Mailpit (host SMTP port 1025), and the Keycloak Dev
/// Service resolves `mailpit` only when it joins that Compose network. A portal started first provisions a Keycloak that
/// cannot reach Mailpit, so access-code mails vanish without an error. Failing at startup names the rule instead.
///
/// The check is a stand-in: it asks whether anything listens on localhost:1025, not whether the shared Keycloak is on
/// Mailpit's Compose network, so another SMTP sink on that port (or a Mailpit left running after asr-service exited)
/// also passes it. It runs on [StartupEvent], after this portal's Keycloak Dev Service has started. In dev mode neither
/// a startup exception nor `Quarkus.asyncExit` ends the JVM (the dev-mode exit handler waits for a restart command),
/// which would leave the provisioned Keycloak running for asr-service to adopt. So on a failed first start the guard
/// calls `System.exit(1)` from a separate thread, which runs the shutdown hooks that stop the dev-service containers and
/// leaves nothing for a later reload to adopt.
///
/// [StartupEvent] fires again on every live reload. By then the Keycloak exists from a first start that passed the
/// check, so there is no container to remove and an exit would only kill the portal for an unrelated code edit: a reload
/// start logs a warning and continues. The first start is recorded in a system property, because a live reload discards
/// static state with the application classloader.
@ApplicationScoped
@IfBuildProfile("dev")
public class DevStartOrderGuard {

    static final int MAILPIT_SMTP_PORT = 1025;
    static final String CHECKED_PROPERTY = "bdi.portal.dev-start-order-guard.checked";
    private static final int CONNECT_TIMEOUT_MILLIS = 1_000;
    private static final Logger LOG = Logger.getLogger(DevStartOrderGuard.class);

    /// Whether Mailpit's SMTP endpoint accepts a connection.
    @FunctionalInterface
    interface MailpitProbe {
        boolean reachable();
    }

    /// Ends the process, because an exception from a dev-mode startup observer does not.
    @FunctionalInterface
    interface Exit {
        void now();
    }

    void onStart(@Observes StartupEvent event) {
        verify(DevStartOrderGuard::mailpitListening, DevStartOrderGuard::exitJvm);
    }

    /// On the JVM's first start, a missing Mailpit runs `exit` and fails the start; on a live-reload start it only logs
    /// a warning.
    ///
    /// @throws IllegalStateException when the probe finds no Mailpit on the first start, naming the start order rule;
    ///                               `exit` runs first
    static void verify(MailpitProbe probe, Exit exit) {
        var firstStart = System.getProperty(CHECKED_PROPERTY) == null;
        System.setProperty(CHECKED_PROPERTY, "true");
        if (probe.reachable()) {
            return;
        }
        var reason = "no Mailpit answers on localhost:" + MAILPIT_SMTP_PORT
                + ". Mailpit is published only by asr-service's Compose Dev Service, and the Keycloak Dev Service"
                + " resolves 'mailpit' only when it joins that Compose network; a portal started first gets a Keycloak"
                + " that cannot send mail.";
        if (!firstStart) {
            LOG.warn("start asr-service first: " + reason + " This is a live reload, so the portal keeps running;"
                    + " access-code mail fails until asr-service runs again.");
            return;
        }
        var message = "start asr-service first: " + reason
                + " This portal is exiting; start asr-service, then start the portals.";
        LOG.error(message);
        exit.now();
        throw new IllegalStateException(message);
    }

    /// Exits from a separate thread: `System.exit` blocks on the shutdown hooks, which must not run on the
    /// startup thread.
    private static void exitJvm() {
        new Thread(() -> System.exit(1), "dev-start-order-guard-exit").start();
    }

    private static boolean mailpitListening() {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", MAILPIT_SMTP_PORT), CONNECT_TIMEOUT_MILLIS);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
