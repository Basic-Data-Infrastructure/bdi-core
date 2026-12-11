package org.bdinetwork.portal.bff;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;

import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;

/// The problem a relay answers when the backend gave it no answer, telling a timeout apart from an unreachable backend.
/// A timeout (504 `upstream-timeout`) means the request may still have been processed; any other failure (502
/// `upstream-unreachable`) means the backend was never reached. The detail names no internal service, because it reaches
/// the browser.
public final class UpstreamFailure {

    static final String TIMEOUT_TYPE = "urn:asr:problem:upstream-timeout";
    static final String UNREACHABLE_TYPE = "urn:asr:problem:upstream-unreachable";

    private UpstreamFailure() {
    }

    /// The problem for a relay whose hop failed with `failure`.
    public static Response of(IOException failure) {
        if (isTimeout(failure)) {
            return problem(Response.Status.GATEWAY_TIMEOUT, TIMEOUT_TYPE, "The backend did not answer in time");
        }
        return unreachable();
    }

    /// The problem for a relay whose hop could not complete, e.g. because it was interrupted.
    public static Response unreachable() {
        return problem(Response.Status.BAD_GATEWAY, UNREACHABLE_TYPE, "The backend is unreachable");
    }

    /// True when `failure` is the relay giving up on waiting for an answer. A connect timeout is not one: the backend
    /// was never reached, so nothing can have been processed.
    private static boolean isTimeout(IOException failure) {
        return failure instanceof HttpTimeoutException && !(failure instanceof HttpConnectTimeoutException);
    }

    /// Logs a failed hop on the relay's own `log`. Unlike the problem detail, the log line names asr-service: the
    /// operator needs to know which service and which setting to look at.
    public static void log(Logger log, IOException failure, URI target, Duration requestTimeout) {
        if (isTimeout(failure)) {
            log.errorf(failure,
                    "asr-service at %s did not answer within %s; answering 504 — the request may still have been processed",
                    target, requestTimeout);
        } else {
            log.errorf(failure,
                    "asr-service unreachable at %s; answering 502 — check asr-service.api.url and that the service is up",
                    target);
        }
    }

    private static Response problem(Response.Status status, String type, String detail) {
        return Response.status(status)
                .type("application/problem+json")
                .entity(Map.of(
                        "type", type,
                        "title", status.getReasonPhrase(),
                        "status", status.getStatusCode(),
                        "detail", detail))
                .build();
    }
}
