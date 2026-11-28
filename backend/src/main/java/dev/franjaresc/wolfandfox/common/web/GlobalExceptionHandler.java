package dev.franjaresc.wolfandfox.common.web;

import static dev.franjaresc.wolfandfox.common.web.Problems.INVALID_FIELDS;
import static dev.franjaresc.wolfandfox.common.web.Problems.problem;
import static dev.franjaresc.wolfandfox.common.web.Problems.validationProblem;

import dev.franjaresc.wolfandfox.api.generated.model.ProblemCodeDto;
import dev.franjaresc.wolfandfox.common.web.Problems.FieldError;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Maps framework failures and anything unexpected to RFC 7807 problem details. Each module maps its
 * own domain exceptions in an advice of its own, which Spring consults first because of the order
 * here. Details come only from domain messages or fixed text, never from framework, Jackson or
 * database exceptions, because those can expose internals.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final URI INTERNAL_ERROR = URI.create("urn:wolfandfox:problem:internal-error");

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail handleConstraintViolation(ConstraintViolationException exception) {
        var errors = exception.getConstraintViolations().stream()
                .map(GlobalExceptionHandler::toFieldError)
                .toList();
        return validationProblem(INVALID_FIELDS, errors);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception exception) {
        LOG.error("Unexpected error", exception);
        return problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                INTERNAL_ERROR,
                ProblemCodeDto.INTERNAL_ERROR,
                "Internal server error",
                "An unexpected error occurred");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();
        return respond(exception, validationProblem(INVALID_FIELDS, errors), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var errors = exception.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldError(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return respond(exception, validationProblem(INVALID_FIELDS, errors), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(
            TypeMismatchException exception, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var errors = List.of(new FieldError(exception.getPropertyName(), "has an invalid value"));
        return respond(exception, validationProblem(INVALID_FIELDS, errors), headers, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        var body = exception.getCause() instanceof JacksonException jackson && !jackson.getPath().isEmpty()
                ? validationProblem(INVALID_FIELDS, List.of(toFieldError(jackson)))
                : validationProblem("The request body is missing or is not valid JSON", List.of());
        return respond(exception, body, headers, request);
    }

    /** Framework errors, such as 405 and 415, arrive here without a code of ours. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (body instanceof ProblemDetail problem && !hasCode(problem)) {
            problem.setProperty("code", codeFor(status));
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static boolean hasCode(ProblemDetail problem) {
        return problem.getProperties() != null && problem.getProperties().containsKey("code");
    }

    private static ProblemCodeDto codeFor(HttpStatusCode status) {
        if (status.is5xxServerError()) {
            return ProblemCodeDto.INTERNAL_ERROR;
        }
        return status.isSameCodeAs(HttpStatus.NOT_FOUND)
                ? ProblemCodeDto.NOT_FOUND
                : ProblemCodeDto.REQUEST_NOT_SUPPORTED;
    }

    private ResponseEntity<Object> respond(
            Exception exception, ProblemDetail body, HttpHeaders headers, WebRequest request) {
        return handleExceptionInternal(exception, body, headers, HttpStatus.BAD_REQUEST, request);
    }

    private static FieldError toFieldError(JacksonException exception) {
        var field = exception.getPath().stream()
                .map(reference -> reference.getPropertyName() != null
                        ? reference.getPropertyName()
                        : String.valueOf(reference.getIndex()))
                .collect(Collectors.joining("."));
        var message = exception instanceof UnrecognizedPropertyException
                ? "is not a recognized field"
                : "has an invalid value";
        return new FieldError(field, message);
    }

    private static FieldError toFieldError(ConstraintViolation<?> violation) {
        String field = null;
        for (var node : violation.getPropertyPath()) {
            field = node.getName();
        }
        return new FieldError(field, violation.getMessage());
    }
}
