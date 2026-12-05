package dev.nextube.api;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.jobs.InvalidTransitionException;
import dev.nextube.jobs.JobNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** One error shape for the whole API: {"code": "...", "message": "...", ...}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    public record ApiError(String code, String message) {
    }

    @ExceptionHandler(NextubeException.class)
    public ResponseEntity<ApiError> handleNextube(NextubeException e) {
        ReasonCode reason = e.reason();
        return ResponseEntity.status(reason.httpStatus())
                .body(new ApiError(reason.code(), e.getMessage()));
    }

    @ExceptionHandler(JobNotFoundException.class)
    public ResponseEntity<ApiError> handleJobNotFound(JobNotFoundException e) {
        return ResponseEntity.status(404).body(new ApiError("job_not_found", e.getMessage()));
    }

    @ExceptionHandler(InvalidTransitionException.class)
    public ResponseEntity<ApiError> handleInvalidTransition(InvalidTransitionException e) {
        return ResponseEntity.status(409).body(new ApiError("invalid_state", e.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception e) {
        // Options are validated while the JSON is read, so a bad value reaches us wrapped by Jackson.
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof NextubeException nextube) {
                return handleNextube(nextube);
            }
        }
        if (e instanceof MethodArgumentNotValidException invalid
                && !invalid.getBindingResult().getFieldErrors().isEmpty()) {
            var error = invalid.getBindingResult().getFieldErrors().get(0);
            return ResponseEntity.badRequest()
                    .body(new ApiError("bad_request", error.getField() + " " + error.getDefaultMessage()));
        }
        return ResponseEntity.badRequest()
                .body(new ApiError("bad_request",
                        "The request body is missing or is not valid JSON. Check the field names."));
    }
}
