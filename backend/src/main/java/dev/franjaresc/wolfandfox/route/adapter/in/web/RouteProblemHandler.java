package dev.franjaresc.wolfandfox.route.adapter.in.web;

import static dev.franjaresc.wolfandfox.common.web.Problems.INVALID_FIELDS;
import static dev.franjaresc.wolfandfox.common.web.Problems.problem;
import static dev.franjaresc.wolfandfox.common.web.Problems.validationProblem;

import dev.franjaresc.wolfandfox.api.generated.model.ProblemCodeDto;
import dev.franjaresc.wolfandfox.common.web.Problems.FieldError;
import dev.franjaresc.wolfandfox.route.domain.ClosureDateInFutureException;
import dev.franjaresc.wolfandfox.route.domain.DuplicateRouteClosureException;
import dev.franjaresc.wolfandfox.route.domain.InvalidRouteClosureException;
import dev.franjaresc.wolfandfox.route.domain.RouteClosureNotFoundException;
import java.net.URI;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps this module's domain exceptions to problem details. Its order puts it before the shared
 * handler, whose catch-all for Exception would otherwise answer first.
 */
@RestControllerAdvice
@Order(0)
class RouteProblemHandler {

    private static final URI DUPLICATE = URI.create("urn:wolfandfox:problem:duplicate-route-closure");
    private static final URI NOT_FOUND = URI.create("urn:wolfandfox:problem:route-closure-not-found");

    @ExceptionHandler(DuplicateRouteClosureException.class)
    ProblemDetail handleDuplicate(DuplicateRouteClosureException exception) {
        return problem(
                HttpStatus.CONFLICT,
                DUPLICATE,
                ProblemCodeDto.ROUTE_CLOSURE_DUPLICATE,
                "Route already closed",
                exception.getMessage());
    }

    @ExceptionHandler(RouteClosureNotFoundException.class)
    ProblemDetail handleNotFound(RouteClosureNotFoundException exception) {
        return problem(
                HttpStatus.NOT_FOUND,
                NOT_FOUND,
                ProblemCodeDto.NOT_FOUND,
                "Route closure not found",
                exception.getMessage());
    }

    /** More specific than the handler below, so Spring picks it for this subclass. */
    @ExceptionHandler(ClosureDateInFutureException.class)
    ProblemDetail handleFutureDate(ClosureDateInFutureException exception) {
        return validationProblem(INVALID_FIELDS, List.of(new FieldError("closureDate", "must not be in the future")));
    }

    @ExceptionHandler(InvalidRouteClosureException.class)
    ProblemDetail handleInvalid(InvalidRouteClosureException exception) {
        return validationProblem(exception.getMessage(), List.of());
    }
}
