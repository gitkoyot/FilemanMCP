package com.example.filemanmcp.web;

import com.example.filemanmcp.log.LogAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.Map;

/**
 * Maps the one domain exception the REST layer can raise onto a 400 with a plain message.
 *
 * <p>
 * A rejected path or a bad regular expression is caller error, not a server fault, and
 * returning 500 for it would send anyone debugging the agent looking in the wrong place.
 * MCP callers do not go through this advice: Spring AI turns a thrown exception into an
 * MCP tool error itself.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(LogAccessException.class)
    public ResponseEntity<Map<String, Object>> handleLogAccess(LogAccessException ex) {
        return ResponseEntity.badRequest()
                .body(Map.of("timestamp", Instant.now().toString(), "status", HttpStatus.BAD_REQUEST.value(), "error",
                        HttpStatus.BAD_REQUEST.getReasonPhrase(), "message", ex.getMessage()));
    }

}
