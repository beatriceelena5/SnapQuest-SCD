package ro.snapquest.contest.controller;

import jakarta.validation.ConstraintViolationException;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ro.snapquest.contest.config.ProblemResponses;
import ro.snapquest.contest.generated.dto.ProblemResponse;
import ro.snapquest.contest.service.*;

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
        String fields = error.getBindingResult().getFieldErrors().stream()
                .map(item -> item.getField()).distinct().sorted().reduce((a, b) -> a + ", " + b).orElse("request");
        return problem(HttpStatus.BAD_REQUEST, "Campuri invalide: " + fields + ". Verifica valorile si limitele din contract.");
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemResponse> invalidConstraints(ConstraintViolationException error) {
        return problem(HttpStatus.BAD_REQUEST, "Datele concursului nu respecta campurile obligatorii sau limitele aprobate.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            HandlerMethodValidationException.class})
    ResponseEntity<ProblemResponse> unreadable(Exception error) {
        return problem(HttpStatus.BAD_REQUEST, "JSON neconform, data fara offset sau identificator UUID invalid.");
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ProblemResponse> unavailable(Exception error) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "Baza de date a concursurilor este temporar indisponibila.");
    }

    private ResponseEntity<ProblemResponse> problem(HttpStatus status, String detail) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(ProblemResponses.body(status, detail));
    }
}
