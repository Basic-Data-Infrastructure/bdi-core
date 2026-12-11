package org.bdinetwork.asr.error.rest;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import jakarta.validation.ConstraintViolationException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response.Status;
import jakarta.ws.rs.core.Response.StatusType;

import org.bdinetwork.asr.error.ConstraintViolationMapper;
import org.bdinetwork.asr.error.ProblemDetailProvider;
import org.bdinetwork.asr.error.ProblemException;
import org.bdinetwork.asr.error.ViolationError;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.ClientWebApplicationException;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;
import org.jspecify.annotations.Nullable;

import static java.util.Comparator.comparing;

/// The single exception mapper of the service: turns every failure into an RFC 9457 problem detail. Resources and
/// services leave error-response building to this class.
public class GlobalExceptionMapper {

    private static final Logger log = Logger.getLogger(GlobalExceptionMapper.class);

    /// The fixed message RESTEasy Reactive's multipart parser gives when the declared boundary does not match the
    /// request body; see `org.jboss.resteasy.reactive.server.core.multipart.MultiPartParserDefinition`.
    private static final String MALFORMED_MULTIPART_BODY_MESSAGE = "Connection terminated parsing multipart request";

    /**
     * Maps any exception implementing {@link ProblemDetailProvider} to an RFC 9457 response.
     */
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> onProblem(ProblemException e) {
        var status = Status.fromStatusCode(e.getStatus());
        var title = e.getTitle() != null ? e.getTitle() : status.getReasonPhrase();
        log.debugf("Problem detail provided by exception [%s]: %s (status %d)",
                e.getClass().getSimpleName(), title, e.getStatus());
        return RestResponse.status(status, ProblemDetails.from(e, title));
    }

    /// Maps a Bean Validation failure to 400 with per-field `errors`.
    ///
    /// @apiNote Declared as its own mapper method so it takes precedence over quarkus-hibernate-validator's default.
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> onConstraintViolation(ConstraintViolationException e) {
        var errors = e.getConstraintViolations().stream().map(ConstraintViolationMapper::map)
                .sorted(comparing(ViolationError::field).thenComparing(ViolationError::message)).toList();
        log.debugf("Validation failed: %d violation(s)", errors.size());
        return problem(Status.BAD_REQUEST, "Validation failed", errors);
    }

    /// Maps a multipart-parse failure (a payload whose boundary does not match its body, so RESTEasy Reactive's
    /// multipart parser gives up mid-stream) to 400: the request failed because the payload itself was malformed, not
    /// because of a server fault.
    ///
    /// @apiNote RESTEasy Reactive's multipart parser reports this failure as a bare `java.io.IOException` with a fixed
    ///          message, so it cannot be narrowed by exception type. Any other `IOException` reaching the REST boundary
    ///          (a temp-file write failure, a client aborting mid-body, a storage read failure, ...) is an unexpected
    ///          server-side fault, not the caller's error, and is treated the same as the unexpected-fault branch of
    ///          [#onThrowable].
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> onRequestBodyIOException(IOException e) {
        if (!MALFORMED_MULTIPART_BODY_MESSAGE.equals(e.getMessage())) {
            log.error("Unexpected I/O failure at the REST boundary", e);
            return problem(Status.INTERNAL_SERVER_ERROR, "Internal Server Error", List.of());
        }
        log.debugf("Malformed request body: %s", e.getMessage());
        return problem(Status.BAD_REQUEST, "Malformed request body", List.of());
    }

    /// Maps an ownership-guard denial to 403: the coarse role check passed at the resource layer, and the
    /// data-dependent check then found the caller does not own the request.
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> onSecurity(SecurityException e) {
        log.debugf("Ownership guard denied: %s", e.getMessage());
        return problem(Status.FORBIDDEN, e.getMessage(), List.of());
    }

    /// Maps any remaining failure: a failed outbound REST-client call ([ClientWebApplicationException], whatever its
    /// upstream status) becomes 502, any other [WebApplicationException] keeps its own status, anything else becomes
    /// 500.
    ///
    /// @apiNote The 502 covers every outbound REST-client failure that escapes, not only a refused Keycloak admin
    ///          credential: an upstream 404 or 409 is a 502 here too, and each is logged at error level.
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> onThrowable(Throwable t) {
        return switch (t) {
        // A failed outbound REST-client call (the Keycloak admin client). Its 401/403 is OUR credential being refused,
        // not the caller's: relaying it would read to the BFF as "session gone" and loop the SPA.
        case ClientWebApplicationException c -> {
            log.errorf(c, "Upstream call failed with %d: %s", c.getResponse().getStatus(), c.getMessage());
            yield problem(Status.BAD_GATEWAY, "Upstream service call failed", List.of());
        }
        case WebApplicationException w -> {
            var status = Status.fromStatusCode(w.getResponse().getStatus());
            if (status.getFamily() == Status.Family.SERVER_ERROR) {
                log.errorf(w, "Web application exception %s: %s", status, w.getMessage());
            } else {
                log.debugf("Web application exception %s: %s", status, w.getMessage());
            }
            yield problem(status, w.getMessage(), List.of());
        }
        default -> {
            log.error("Unexpected exception", t);
            yield problem(Status.INTERNAL_SERVER_ERROR, "Internal Server Error", List.of());
        }
        };
    }

    /// Builds the problem-detail response for a status, detail and error list.
    ///
    /// @param detail may be null for an exception without a message; RFC 9457 makes `detail` optional and the body omits
    ///               empty members, so the problem carries `title` and `status` only
    private static RestResponse<ProblemDetails> problem(
            StatusType status,
            @Nullable String detail,
            List<ViolationError> errors) {
        return problem(URI.create("about:blank"), status.getReasonPhrase(), status, detail, errors);
    }

    /// Builds the problem-detail response for a named `type` URN and a real title.
    private static RestResponse<ProblemDetails> problem(
            URI type,
            String title,
            StatusType status,
            @Nullable String detail,
            List<ViolationError> errors) {
        var body = new ProblemDetails(type, title, status.getStatusCode(), detail, null, errors);
        return RestResponse.status(status, body);
    }
}
