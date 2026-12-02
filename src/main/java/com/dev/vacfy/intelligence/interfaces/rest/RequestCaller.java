package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import jakarta.servlet.http.HttpServletRequest;

/** Quién hace la petición, según los atributos que deja el filtro de sesión ("userId" y "userRole"). */
final class RequestCaller {
    private RequestCaller() { }

    static Caller from(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        Object role = request.getAttribute("userRole");
        return new Caller(userId == null ? null : userId.toString(), role != null && "SUPERVISOR".equals(role.toString()));
    }
}
