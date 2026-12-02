package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.interfaces.rest.resources.IntelligenceResources.ErrorResource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

/** Errores de VacTy Intelligence con el mismo formato JSON que el resto de la API ("message" para el usuario). */
@RestControllerAdvice
public class IntelligenceExceptionHandler {

    @ExceptionHandler(IntelligenceException.class)
    public ResponseEntity<ErrorResource> handle(IntelligenceException e, HttpServletRequest request) {
        HttpStatus status = switch (e.getKind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(new ErrorResource(Instant.now().toString(), status.value(),
                status.getReasonPhrase(), e.getMessage(), request.getRequestURI()));
    }
}
