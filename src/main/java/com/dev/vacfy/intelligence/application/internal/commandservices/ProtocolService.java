package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.aggregates.ProtocolChunk;
import com.dev.vacfy.intelligence.domain.model.aggregates.ProtocolDocument;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProcedureView;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProtocolFragment;
import com.dev.vacfy.intelligence.domain.model.views.ProtocolViews.ProtocolView;
import com.dev.vacfy.intelligence.domain.services.PreventiveProcedures;
import com.dev.vacfy.intelligence.domain.services.ProtocolChunker;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.ProtocolChunkRepository;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.ProtocolDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Catálogo versionado de protocolos y procedimientos (Knowledge / RAG). Lo escribe y aprueba un supervisor; la IA
 * solo lee fragmentos de versiones APROBADO, y cada cita lleva código, versión y sección.
 */
@Service
public class ProtocolService {
    private static final Logger LOGGER = LoggerFactory.getLogger(ProtocolService.class);
    private static final Pattern CODE = Pattern.compile("[A-Z0-9][A-Z0-9-]{2,39}");
    private static final int MAX_CONTENT = 200_000;

    private final ProtocolDocumentRepository documents;
    private final ProtocolChunkRepository chunks;
    private final Clock clock = Clock.systemUTC();

    public ProtocolService(ProtocolDocumentRepository documents, ProtocolChunkRepository chunks) {
        this.documents = documents;
        this.chunks = chunks;
    }

    /** Crea la versión 1 (BORRADOR) de los procedimientos preventivos que aún no existen. */
    @EventListener(ApplicationReadyEvent.class)
    public void seedProcedures() {
        try {
            for (PreventiveProcedures.Seed seed : PreventiveProcedures.SEEDS) {
                if (documents.existsByCode(seed.code())) continue;
                save(new ProtocolDocument(seed.code(), 1, ProtocolDocument.Kind.PROCEDIMIENTO, seed.title(),
                        "Texto inicial de la app móvil VacTy (pendiente de revisión por personal de salud)",
                        seed.content(), Caller.SYSTEM, clock.instant()));
            }
        } catch (Exception e) {
            LOGGER.warn("No se pudieron crear los procedimientos preventivos iniciales", e);
        }
    }

    public List<ProtocolView> list() {
        List<ProtocolDocument> all = documents.findAllByOrderByCodeAscVersionDesc();
        return all.stream().map(d -> view(d, false)).toList();
    }

    public ProtocolView get(Long id) {
        return view(find(id), true);
    }

    @Transactional
    public ProtocolView create(Caller caller, String code, String kind, String title, String source, String content) {
        caller.requireSupervisor("cargar protocolos");
        String normalizedCode = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!CODE.matcher(normalizedCode).matches()) {
            throw IntelligenceException.invalid("El código debe tener de 3 a 40 caracteres: letras mayúsculas, números y guiones (p. ej. NTS-CADENA-FRIO).");
        }
        ProtocolDocument.Kind parsedKind;
        try {
            parsedKind = kind == null || kind.isBlank() ? ProtocolDocument.Kind.PROTOCOLO
                    : ProtocolDocument.Kind.valueOf(kind.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw IntelligenceException.invalid("kind debe ser PROTOCOLO o PROCEDIMIENTO.");
        }
        if (title == null || title.isBlank() || title.length() > 200) {
            throw IntelligenceException.invalid("El título es obligatorio (hasta 200 caracteres).");
        }
        if (content == null || content.isBlank()) throw IntelligenceException.invalid("El contenido es obligatorio.");
        if (content.length() > MAX_CONTENT) {
            throw IntelligenceException.invalid("El contenido admite hasta " + MAX_CONTENT + " caracteres. Divídalo en varios documentos.");
        }
        if (source != null && source.length() > 300) throw IntelligenceException.invalid("La fuente admite hasta 300 caracteres.");
        int version = documents.findFirstByCodeOrderByVersionDesc(normalizedCode).map(d -> d.getVersion() + 1).orElse(1);
        ProtocolDocument saved = save(new ProtocolDocument(normalizedCode, version, parsedKind, title.trim(),
                source == null || source.isBlank() ? null : source.trim(), content.strip(), caller.userId(), clock.instant()));
        return view(saved, true);
    }

    @Transactional
    public ProtocolView approve(Caller caller, Long id) {
        caller.requireSupervisor("aprobar protocolos");
        ProtocolDocument document = find(id);
        if (document.getStatus() == ProtocolDocument.Status.REEMPLAZADO) {
            throw IntelligenceException.conflict("Esta versión ya fue reemplazada por otra aprobada.");
        }
        if (document.isApproved()) return view(document, true);
        documents.findFirstByCodeAndStatus(document.getCode(), ProtocolDocument.Status.APROBADO).ifPresent(previous -> {
            previous.supersede();
            documents.save(previous);
        });
        document.approve(caller.userId(), clock.instant());
        return view(documents.save(document), true);
    }

    /** Procedimiento sugerido: la versión aprobada vigente o, si no hay, la última en BORRADOR. */
    public Optional<ProcedureView> procedure(String code) {
        try {
            return documents.findFirstByCodeAndStatus(code, ProtocolDocument.Status.APROBADO)
                    .or(() -> documents.findFirstByCodeOrderByVersionDesc(code))
                    .map(d -> new ProcedureView(d.getCode(), d.getVersion(), d.getStatus().name(), d.isApproved(),
                            d.getTitle(), d.getContent()));
        } catch (Exception e) {
            LOGGER.warn("No se pudo leer el procedimiento {}", code);
            return Optional.empty();
        }
    }

    /** Fragmentos de protocolos APROBADOS relevantes para el texto (búsqueda de texto completo). Nunca falla. */
    public List<ProtocolFragment> search(String text, int limit) {
        String query = ProtocolChunker.toOrQuery(text, 16);
        if (query.isEmpty()) return List.of();
        try {
            List<Long> ids = chunks.searchApproved(query, Math.max(1, Math.min(limit, 10)));
            if (ids.isEmpty()) return List.of();
            Map<Long, ProtocolChunk> byId = chunks.findAllById(ids).stream()
                    .collect(Collectors.toMap(ProtocolChunk::getId, Function.identity()));
            Map<Long, ProtocolDocument> docs = documents.findAllById(
                            byId.values().stream().map(ProtocolChunk::getDocumentId).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(ProtocolDocument::getId, Function.identity()));
            List<ProtocolFragment> result = new ArrayList<>();
            for (Long id : ids) {
                ProtocolChunk chunk = byId.get(id);
                ProtocolDocument doc = chunk == null ? null : docs.get(chunk.getDocumentId());
                if (doc == null || !doc.isApproved()) continue;
                result.add(new ProtocolFragment(chunk.getId(), doc.getCode(), doc.getVersion(), doc.getTitle(),
                        chunk.getSection(), doc.getSource(), chunk.getText()));
            }
            return result;
        } catch (Exception e) {
            LOGGER.warn("La búsqueda de protocolos falló; se continúa sin fuentes ({})", e.getClass().getSimpleName());
            return List.of();
        }
    }

    // ---------------------------------------------------------------------------------------------

    private ProtocolDocument save(ProtocolDocument document) {
        ProtocolDocument saved = documents.save(document);
        chunks.deleteByDocumentId(saved.getId());
        List<ProtocolChunker.Chunk> parts = ProtocolChunker.split(saved.getContent());
        for (int i = 0; i < parts.size(); i++) {
            chunks.save(new ProtocolChunk(saved.getId(), i + 1, parts.get(i).section() != null ? parts.get(i).section()
                    : saved.getTitle(), parts.get(i).text()));
        }
        return saved;
    }

    private ProtocolDocument find(Long id) {
        return documents.findById(id).orElseThrow(() -> IntelligenceException.notFound("El protocolo " + id + " no existe."));
    }

    private ProtocolView view(ProtocolDocument d, boolean withContent) {
        int fragments = withContent ? chunks.findByDocumentIdOrderByOrdinalAsc(d.getId()).size() : 0;
        return new ProtocolView(d.getId(), d.getCode(), d.getVersion(), d.getKind().name(), d.getTitle(), d.getSource(),
                d.getStatus().name(), d.getCreatedBy(), d.getCreatedAt(), d.getApprovedBy(), d.getApprovedAt(),
                fragments, withContent ? d.getContent() : null);
    }
}
