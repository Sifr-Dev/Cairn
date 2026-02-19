package dev.sifr.cairn.api;

import dev.sifr.cairn.service.AttestationNotFoundException;
import dev.sifr.cairn.service.BuilderNotFoundException;
import dev.sifr.cairn.service.CairnNotFoundException;
import dev.sifr.cairn.service.CheckpointConflictException;
import dev.sifr.cairn.service.DuplicateBuilderException;
import dev.sifr.cairn.service.DuplicateCairnException;
import dev.sifr.cairn.service.DuplicateKeyException;
import dev.sifr.cairn.service.InvalidPreconditionException;
import dev.sifr.cairn.service.InvalidSignatureException;
import dev.sifr.cairn.service.InvalidStateException;
import dev.sifr.cairn.service.KeyNotFoundException;
import dev.sifr.cairn.service.PayloadTooLargeException;
import dev.sifr.cairn.service.PreconditionFailedException;
import dev.sifr.cairn.service.PreconditionRequiredException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Translates every failure into RFC 7807 {@code application/problem+json}.
 *
 * <p>Two rules are enforced here: internal exception text never reaches a client
 * (only the generic fallback handler sees unexpected exceptions, and it logs them
 * with the correlation id instead), and every problem document carries the
 * correlation id used by the logs.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final URI VALIDATION_TYPE = URI.create("https://cairn.dev/problems/validation");

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of(
                        "field", error.getField(),
                        "message", error.getDefaultMessage() == null ? "invalid value" : error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = problem(status.value(), "Request validation failed",
                "one or more fields are invalid", request);
        problem.setType(VALIDATION_TYPE);
        problem.setProperty("errors", errors);
        return respond(status, problem);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers, HttpStatusCode status,
                                                                            WebRequest request) {
        List<Map<String, String>> errors = new ArrayList<>();
        ex.getParameterValidationResults().forEach(result -> {
            String parameter = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().forEach(error -> errors.add(Map.of(
                    "field", parameter == null ? "parameter" : parameter,
                    "message", error.getDefaultMessage() == null ? "invalid value" : error.getDefaultMessage())));
        });
        ProblemDetail problem = problem(status.value(), "Request validation failed",
                "one or more parameters are invalid", request);
        problem.setType(VALIDATION_TYPE);
        problem.setProperty("errors", errors);
        return respond(status, problem);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem = problem(status.value(), "Malformed request body",
                "the request body is not valid JSON for this endpoint", request);
        problem.setType(VALIDATION_TYPE);
        return respond(status, problem);
    }

    @ExceptionHandler(CairnNotFoundException.class)
    public ResponseEntity<Object> cairnNotFound(CairnNotFoundException ex, WebRequest request) {
        ProblemDetail problem = problem(404, "Cairn not found", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/cairn-not-found"));
        return respond(HttpStatus.NOT_FOUND, problem);
    }

    @ExceptionHandler(AttestationNotFoundException.class)
    public ResponseEntity<Object> attestationNotFound(AttestationNotFoundException ex, WebRequest request) {
        ProblemDetail problem = problem(404, "Attestation not found", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/attestation-not-found"));
        return respond(HttpStatus.NOT_FOUND, problem);
    }

    @ExceptionHandler(DuplicateCairnException.class)
    public ResponseEntity<Object> duplicate(DuplicateCairnException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Cairn already exists", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/duplicate-cairn"));
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(InvalidStateException.class)
    public ResponseEntity<Object> invalidState(InvalidStateException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Cairn state forbids this operation", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/invalid-state"));
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(PreconditionRequiredException.class)
    public ResponseEntity<Object> preconditionRequired(PreconditionRequiredException ex, WebRequest request) {
        ProblemDetail problem = problem(428, "If-Match required", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/precondition-required"));
        return respond(HttpStatus.PRECONDITION_REQUIRED, problem);
    }

    @ExceptionHandler(PreconditionFailedException.class)
    public ResponseEntity<Object> preconditionFailed(PreconditionFailedException ex, WebRequest request) {
        ProblemDetail problem = problem(412, "If-Match does not match", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/precondition-failed"));
        return ResponseEntity.status(HttpStatus.PRECONDITION_FAILED)
                .eTag(ex.getCurrentETag())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @ExceptionHandler(InvalidPreconditionException.class)
    public ResponseEntity<Object> invalidPrecondition(InvalidPreconditionException ex, WebRequest request) {
        ProblemDetail problem = problem(400, "Invalid If-Match", ex.getMessage(), request);
        problem.setType(VALIDATION_TYPE);
        return respond(HttpStatus.BAD_REQUEST, problem);
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    public ResponseEntity<Object> payloadTooLarge(PayloadTooLargeException ex, WebRequest request) {
        ProblemDetail problem = problem(413, "Payload too large", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/payload-too-large"));
        return respond(HttpStatus.PAYLOAD_TOO_LARGE, problem);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Object> illegalArgument(IllegalArgumentException ex, WebRequest request) {
        ProblemDetail problem = problem(400, "Invalid request", ex.getMessage(), request);
        problem.setType(VALIDATION_TYPE);
        return respond(HttpStatus.BAD_REQUEST, problem);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Object> badCredentials(BadCredentialsException ex, WebRequest request) {
        ProblemDetail problem = problem(401, "Unauthorized", "invalid client credentials", request);
        problem.setType(URI.create("https://cairn.dev/problems/unauthenticated"));
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> accessDenied(AccessDeniedException ex, WebRequest request) {
        ProblemDetail problem = problem(403, "Forbidden",
                "the authenticated principal lacks the required role", request);
        problem.setType(URI.create("https://cairn.dev/problems/forbidden"));
        return respond(HttpStatus.FORBIDDEN, problem);
    }

    @ExceptionHandler(BuilderNotFoundException.class)
    public ResponseEntity<Object> builderNotFound(BuilderNotFoundException ex, WebRequest request) {
        ProblemDetail problem = problem(404, "Builder not found", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/builder-not-found"));
        return respond(HttpStatus.NOT_FOUND, problem);
    }

    @ExceptionHandler(KeyNotFoundException.class)
    public ResponseEntity<Object> keyNotFound(KeyNotFoundException ex, WebRequest request) {
        ProblemDetail problem = problem(404, "Key not found", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/key-not-found"));
        return respond(HttpStatus.NOT_FOUND, problem);
    }

    @ExceptionHandler(DuplicateBuilderException.class)
    public ResponseEntity<Object> duplicateBuilder(DuplicateBuilderException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Builder already exists", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/duplicate-builder"));
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<Object> duplicateKey(DuplicateKeyException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Key already registered", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/duplicate-key"));
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(InvalidSignatureException.class)
    public ResponseEntity<Object> invalidSignature(InvalidSignatureException ex, WebRequest request) {
        ProblemDetail problem = problem(422, "Signature verification failed", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/invalid-signature"));
        problem.setProperty("signatureStatus", ex.getStatus().name());
        if (ex.getKeyId() != null) {
            problem.setProperty("keyId", ex.getKeyId());
        }
        return respond(HttpStatus.UNPROCESSABLE_ENTITY, problem);
    }

    @ExceptionHandler(CheckpointConflictException.class)
    public ResponseEntity<Object> checkpointConflict(CheckpointConflictException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Checkpoint conflict", ex.getMessage(), request);
        problem.setType(URI.create("https://cairn.dev/problems/checkpoint-conflict"));
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> constraintViolation(ConstraintViolationException ex, WebRequest request) {
        List<Map<String, String>> errors = ex.getConstraintViolations().stream()
                .map(violation -> Map.of(
                        "field", lastNode(violation.getPropertyPath().toString()),
                        "message", violation.getMessage()))
                .toList();
        ProblemDetail problem = problem(400, "Request validation failed",
                "one or more parameters are invalid", request);
        problem.setType(VALIDATION_TYPE);
        problem.setProperty("errors", errors);
        return respond(HttpStatus.BAD_REQUEST, problem);
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, DataIntegrityViolationException.class})
    public ResponseEntity<Object> concurrentModification(RuntimeException ex, WebRequest request) {
        ProblemDetail problem = problem(409, "Concurrent modification",
                "the resource changed while this request was being applied; re-read it and retry", request);
        problem.setType(URI.create("https://cairn.dev/problems/concurrent-modification"));
        log.warn("concurrent modification: {}", ex.getClass().getSimpleName());
        return respond(HttpStatus.CONFLICT, problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> unexpected(Exception ex, WebRequest request) {
        ProblemDetail problem = problem(500, "Internal server error",
                "the request could not be completed", request);
        problem.setType(URI.create("https://cairn.dev/problems/internal-error"));
        log.error("unhandled error correlationId={}", correlationId(request), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, problem);
    }

    /**
     * Attaches the correlation id (and problem content type) to every problem the
     * base class produces, for example 405 and 415.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail detail) {
            String correlationId = correlationId(request);
            if (correlationId != null) {
                detail.setProperty("correlationId", correlationId);
            }
            return ResponseEntity.status(statusCode)
                    .headers(headers)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(detail);
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }

    private static ProblemDetail problem(int status, String title, String detail, WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
        problem.setTitle(title);
        String correlationId = correlationId(request);
        if (correlationId != null) {
            problem.setProperty("correlationId", correlationId);
        }
        if (request instanceof ServletWebRequest servletRequest) {
            HttpServletRequest http = servletRequest.getRequest();
            problem.setInstance(URI.create(http.getRequestURI()));
        }
        return problem;
    }

    private static ResponseEntity<Object> respond(HttpStatusCode status, ProblemDetail problem) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        String name = dot < 0 ? propertyPath : propertyPath.substring(dot + 1);
        int bracket = name.indexOf('[');
        return bracket < 0 ? name : name.substring(0, bracket);
    }

    private static String correlationId(WebRequest request) {
        Object value = request.getAttribute(ProblemWriter.CORRELATION_ID_ATTRIBUTE, WebRequest.SCOPE_REQUEST);
        return value == null ? null : value.toString();
    }
}
