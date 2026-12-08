package ro.snapquest.contest.exception;

import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ro.snapquest.contest.controller.ContestController;
import ro.snapquest.contest.generated.dto.ProblemResponse;

@Order(0)
@RestControllerAdvice(assignableTypes = ContestController.class)
public class ContestExceptionHandler {
    @ExceptionHandler(ContestNotFoundException.class)
    ResponseEntity<ProblemResponse> missing(ContestNotFoundException error) {
        return problem(HttpStatus.NOT_FOUND, error.getMessage());
    }

    @ExceptionHandler(OrganizerProfileRequiredException.class)
    ResponseEntity<ProblemResponse> profileRequired(OrganizerProfileRequiredException error) {
        return problem(HttpStatus.CONFLICT, error.getMessage());
    }

    @ExceptionHandler(InvalidContestException.class)
    ResponseEntity<ProblemResponse> invalidInterval(InvalidContestException error) {
        return problem(HttpStatus.BAD_REQUEST, error.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemResponse> invalidFields(MethodArgumentNotValidException error) {
        List<String> invalidFields = error.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getField).distinct().sorted().toList();
        String fields = invalidFields.isEmpty() ? "request" : String.join(", ", invalidFields);
        return problem(HttpStatus.BAD_REQUEST, "Invalid fields: " + fields + ". Check the required values and limits.");
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemResponse> invalidConstraints(ConstraintViolationException error) {
        return problem(HttpStatus.BAD_REQUEST, "Contest data does not meet the required fields or validation limits.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            HandlerMethodValidationException.class})
    ResponseEntity<ProblemResponse> unreadable(Exception error) {
        return problem(HttpStatus.BAD_REQUEST, "Invalid JSON, date-time offset or UUID.");
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ProblemResponse> unavailable(Exception error) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "The contest database is temporarily unavailable.");
    }

    private ResponseEntity<ProblemResponse> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ProblemResponses.body(status, detail));
    }
}
