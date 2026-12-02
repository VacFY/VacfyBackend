package com.dev.vacfy.intelligence.domain.model.views;

import java.time.Instant;

/** Vistas del catálogo de protocolos. */
public final class ProtocolViews {
    private ProtocolViews() { }

    public record ProtocolView(Long id, String code, int version, String kind, String title, String source, String status,
                               String createdBy, Instant createdAt, String approvedBy, Instant approvedAt,
                               int fragments, String content) { }

    /**
     * Procedimiento preventivo sugerido.
     *
     * @param approved false = BORRADOR: todavía no lo aprobó el personal de salud
     */
    public record ProcedureView(String code, int version, String status, boolean approved, String title, String text) { }

    /** Fragmento de un protocolo APROBADO, citable como fuente. */
    public record ProtocolFragment(Long fragmentId, String code, int version, String title, String section, String source,
                                   String text) {
        /** "NTS-CADENA-FRIO v2 · Transporte" */
        public String citation() {
            return code + " v" + version + (section == null ? "" : " · " + section);
        }
    }
}
