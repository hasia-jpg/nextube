package dev.nextube.api;

import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** One error shape for the whole API: {"code": "...", "message": "..."}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    public record ApiError(String code, String message) {
    }

    @ExceptionHandler(NextubeException.class)
    public ResponseEntity<ApiError> handleNextube(NextubeException e) {
        ReasonCode reason = e.reason();
        return ResponseEntity.status(reason.httpStatus())
                .body(new ApiError(reason.code(), reason.message()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception e) {
        return ResponseEntity.badRequest()
                .body(new ApiError("bad_request", "Send a JSON body like {\"url\": \"https://...\"}."));
    }
}
