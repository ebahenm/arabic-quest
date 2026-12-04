// Maps exceptions to consistent, secret-sanitized JSON error responses with correlation IDs and zero stack traces.
package com.arabicquest.config;

import com.arabicquest.service.AiErrorSanitizer;
import com.arabicquest.service.DatabaseAvailabilityService;
import com.arabicquest.service.DiagnosticsTrackerService;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final DiagnosticsTrackerService diagnosticsTracker;
    private final DatabaseAvailabilityService databaseAvailabilityService;

    @Autowired
    public GlobalExceptionHandler(
            DiagnosticsTrackerService diagnosticsTracker,
            DatabaseAvailabilityService databaseAvailabilityService) {
        this.diagnosticsTracker = diagnosticsTracker;
        this.databaseAvailabilityService = databaseAvailabilityService;
    }

    public GlobalExceptionHandler() {
        this(null, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(fe ->
                fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        String firstError = fieldErrors.values().stream().findFirst().orElse("Invalid request payload");
        Map<String, Object> body = baseBody(HttpStatus.BAD_REQUEST, firstError, firstError, newCorrelationId());
        body.put("fields", fieldErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .header("X-Correlation-Id", String.valueOf(body.get("correlationId")))
                .body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Map<String, Object>> handleConstraintViolation(ConstraintViolationException ex) {
        String msg = ex.getConstraintViolations().stream()
                .map(cv -> cv.getMessage())
                .findFirst()
                .orElse("Validation error");
        return buildJsonError(HttpStatus.BAD_REQUEST, msg, msg);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class
    })
    public ResponseEntity<Map<String, Object>> handleMalformedRequest(Exception ex) {
        String msg = "Malformed or invalid request parameters";
        return buildJsonError(HttpStatus.BAD_REQUEST, msg, "Please check your input and try again.");
    }

    @ExceptionHandler(AiProviderClientException.class)
    public ResponseEntity<Map<String, Object>> handleAiProviderClientError(AiProviderClientException ex) {
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "AI provider rejected request");
        return buildJsonError(HttpStatus.BAD_REQUEST, msg, msg);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException ex) {
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "Invalid argument");
        HttpStatus status = msg.toLowerCase().contains("not found") ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
        return buildJsonError(status, msg, msg);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalState(IllegalStateException ex) {
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "Operation cannot be completed in current state");
        return buildJsonError(HttpStatus.CONFLICT, msg, msg);
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurity(SecurityException ex) {
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "Forbidden");
        return buildJsonError(HttpStatus.FORBIDDEN, msg, msg);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleAccessDenied(AccessDeniedException ex) {
        return buildJsonError(HttpStatus.FORBIDDEN, "Access denied", "You do not have permission to perform this action.");
    }

    @ExceptionHandler(com.arabicquest.service.AiUsageGuard.AiCostCapExceededException.class)
    public ResponseEntity<Map<String, Object>> handleAiCostCapExceeded(com.arabicquest.service.AiUsageGuard.AiCostCapExceededException ex) {
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "Daily AI usage cap reached.");
        return buildJsonError(HttpStatus.TOO_MANY_REQUESTS, msg, msg);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Map<String, Object>> handleTooManyRequests(TooManyRequestsException ex) {
        String corr = newCorrelationId();
        String msg = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : "Too many requests. Please wait a moment.");
        Map<String, Object> body = baseBody(HttpStatus.TOO_MANY_REQUESTS, msg, msg, corr);
        body.put("retryAfterSeconds", ex.getRetryAfterSeconds());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()))
                .header("X-Correlation-Id", corr)
                .body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Database constraint violation ({})", ex.getClass().getSimpleName());
        String msg = "A record with those details already exists or conflicts with existing data";
        return buildJsonError(HttpStatus.CONFLICT, msg, msg);
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    public ResponseEntity<Map<String, Object>> handleDatabaseUnavailable(Exception ex, HttpServletRequest req) {
        String corr = newCorrelationId();
        if (databaseAvailabilityService != null) {
            databaseAvailabilityService.markUnavailable(ex);
        }
        if (diagnosticsTracker != null) {
            diagnosticsTracker.recordServerError(corr, 503, req != null ? req.getRequestURI() : "/", DatabaseAvailabilityService.sanitizeDbError(ex));
        }
        log.warn("Database unavailable [corr={}]: {}", corr, DatabaseAvailabilityService.sanitizeDbError(ex));
        Map<String, Object> body = baseBody(
                HttpStatus.SERVICE_UNAVAILABLE,
                "We'll be back soon. Service is temporarily reconnecting.",
                "We'll be back soon. Please try again in a moment.",
                corr);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "15")
                .header("X-Correlation-Id", corr)
                .body(body);
    }

    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<Map<String, Object>> handleNotFound(Exception ex) {
        return buildJsonError(HttpStatus.NOT_FOUND, "Resource not found", "The requested page or resource could not be found.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, Object>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return buildJsonError(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method not allowed", "That action is not supported.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleGeneric(Exception ex, HttpServletRequest req) {
        if (isClientDisconnect(ex)) {
            log.debug("Client disconnected before response completed ({})", ex.getClass().getSimpleName());
            return null;
        }
        if (ex instanceof ErrorResponse errResp) {
            HttpStatus st = HttpStatus.resolve(errResp.getStatusCode().value());
            String detail = errResp.getBody().getDetail() != null ? AiErrorSanitizer.sanitizeText(errResp.getBody().getDetail()) : "Request error";
            return buildJsonError(st != null ? st : HttpStatus.BAD_REQUEST, detail, detail);
        }
        String corr = newCorrelationId();
        String safeLog = AiErrorSanitizer.sanitizeText(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
        log.error("Unhandled server exception [corr={}]: {} ({})", corr, safeLog, ex.getClass().getSimpleName());
        if (diagnosticsTracker != null) {
            diagnosticsTracker.recordServerError(corr, 500, req != null ? req.getRequestURI() : "/", safeLog);
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header("X-Correlation-Id", corr)
                .body(baseBody(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "An unexpected server error occurred",
                        "Something went wrong on our end. Please try again shortly (Ref: " + corr + ").",
                        corr));
    }

    private ResponseEntity<Map<String, Object>> buildJsonError(HttpStatus status, String error, String friendlyMessage) {
        String corr = newCorrelationId();
        return ResponseEntity.status(status)
                .header("X-Correlation-Id", corr)
                .body(baseBody(status, error, friendlyMessage, corr));
    }

    private static Map<String, Object> baseBody(HttpStatus status, String error, String message, String correlationId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error);
        body.put("message", message);
        body.put("correlationId", correlationId);
        body.put("status", status.value());
        return body;
    }

    public static String newCorrelationId() {
        return "err-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static boolean isClientDisconnect(Throwable ex) {
        Throwable cur = ex;
        int depth = 0;
        while (cur != null && depth++ < 8) {
            String name = cur.getClass().getName();
            if (name.endsWith("ClientAbortException") || name.endsWith("AsyncRequestNotUsableException")) {
                return true;
            }
            if (cur instanceof java.io.IOException) {
                String msg = cur.getMessage();
                if (msg != null) {
                    String lower = msg.toLowerCase(java.util.Locale.ROOT);
                    if (lower.contains("broken pipe") || lower.contains("connection reset by peer")
                            || lower.contains("aborted by the software")) {
                        return true;
                    }
                }
            }
            cur = cur.getCause();
        }
        return false;
    }
}
