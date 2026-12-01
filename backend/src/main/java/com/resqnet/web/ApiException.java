package com.resqnet.web;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** An error with an HTTP status and a message the frontend can show as is. */
public class ApiException extends RuntimeException {
    public final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** Turns errors into {"message": "..."} JSON responses. */
    @RestControllerAdvice
    public static class Handler {
        @ExceptionHandler(ApiException.class)
        ResponseEntity<Map<String, String>> api(ApiException e) {
            return ResponseEntity.status(e.status).body(Map.of("message", e.getMessage()));
        }

        @ExceptionHandler(MethodArgumentNotValidException.class)
        ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException e) {
            var err = e.getBindingResult().getFieldErrors().stream().findFirst();
            String msg = err.map(f -> f.getDefaultMessage() != null && Character.isUpperCase(f.getDefaultMessage().charAt(0))
                    ? f.getDefaultMessage() : f.getField() + " " + f.getDefaultMessage()).orElse("Invalid request.");
            return ResponseEntity.badRequest().body(Map.of("message", msg));
        }

        @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
        ResponseEntity<Map<String, String>> badParameter(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid value for " + e.getName() + "."));
        }

        @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
        ResponseEntity<Map<String, String>> conflict(org.springframework.dao.DataIntegrityViolationException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", "This conflicts with existing data."));
        }

        @ExceptionHandler(HttpMessageNotReadableException.class)
        ResponseEntity<Map<String, String>> unreadable(HttpMessageNotReadableException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "The request body is not valid JSON."));
        }
    }
}
