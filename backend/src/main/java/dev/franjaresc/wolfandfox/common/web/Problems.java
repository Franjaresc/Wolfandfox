package dev.franjaresc.wolfandfox.common.web;

import dev.franjaresc.wolfandfox.api.generated.model.ProblemCodeDto;
import java.net.URI;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/** Builds RFC 7807 problem details with the shape every module's API shares. */
public final class Problems {

    public static final String INVALID_FIELDS = "One or more fields are invalid";

    private static final URI VALIDATION_ERROR = URI.create("urn:wolfandfox:problem:validation-error");

    /** One invalid field. The frontend shows only the field name, never this message. */
    public record FieldError(String field, String message) {
    }

    private Problems() {
    }

    public static ProblemDetail validationProblem(String detail, List<FieldError> errors) {
        var problem = problem(
                HttpStatus.BAD_REQUEST, VALIDATION_ERROR, ProblemCodeDto.VALIDATION_FAILED, "Invalid request", detail);
        problem.setProperty(
                "errors",
                errors.stream().sorted(Comparator.comparing(FieldError::field)).toList());
        return problem;
    }

    public static ProblemDetail problem(HttpStatus status, URI type, ProblemCodeDto code, String title, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(type);
        problem.setTitle(title);
        problem.setProperty("code", code);
        return problem;
    }
}
