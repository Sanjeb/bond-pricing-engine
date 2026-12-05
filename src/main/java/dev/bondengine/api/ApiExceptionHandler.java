package dev.bondengine.api;

import dev.bondengine.io.ValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;

/** RFC 9457 problem details: 400 for bad input, 422 for valid input that cannot be priced. */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ValidationException.class)
    ProblemDetail invalid(ValidationException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        pd.setTitle("Invalid pricing request");
        pd.setType(URI.create("urn:bondengine:invalid-request"));
        return pd;
    }

    @ExceptionHandler({IllegalArgumentException.class, ArithmeticException.class})
    ProblemDetail unpriceable(RuntimeException e) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        pd.setTitle("Request cannot be priced");
        pd.setType(URI.create("urn:bondengine:unpriceable"));
        return pd;
    }
}
