package com.dev.vacfy.intelligence.domain.exceptions;

/** Errores de VacTy Intelligence con el código HTTP que corresponde. El mensaje se muestra tal cual al usuario. */
public class IntelligenceException extends RuntimeException {
    public enum Kind { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }

    private final Kind kind;

    public IntelligenceException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }

    public static IntelligenceException invalid(String message) {
        return new IntelligenceException(Kind.INVALID, message);
    }

    public static IntelligenceException forbidden(String message) {
        return new IntelligenceException(Kind.FORBIDDEN, message);
    }

    public static IntelligenceException notFound(String message) {
        return new IntelligenceException(Kind.NOT_FOUND, message);
    }

    public static IntelligenceException conflict(String message) {
        return new IntelligenceException(Kind.CONFLICT, message);
    }
}
