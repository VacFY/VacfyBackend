package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiRequest;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiResult;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiTask;
import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.outputs.ReportNarrativeOutput;
import com.dev.vacfy.intelligence.application.internal.support.Json;
import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.aggregates.Incident;
import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentEvidence;
import com.dev.vacfy.intelligence.domain.model.aggregates.Report;
import com.dev.vacfy.intelligence.domain.model.aggregates.ReportVersion;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ForecastValues.ReadingPoint;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.EvidenceKind;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.IncidentStatus;
import com.dev.vacfy.intelligence.domain.model.valueobjects.ReportValues.*;
import com.dev.vacfy.intelligence.domain.model.views.ReportViews.*;
import com.dev.vacfy.intelligence.domain.services.IntelligenceTexts;
import com.dev.vacfy.intelligence.domain.services.NarrativeRules;
import com.dev.vacfy.intelligence.domain.services.ReportMetricsCalculator;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.ContainerRangeData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.JornadaData;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * VacTy Reporting Intelligence. El backend consulta los registros de la jornada o del periodo y calcula las cifras;
 * la IA redacta las secciones con marcadores que el backend reemplaza; si una sección no pasa las reglas (o no hay
 * IA), se usa la plantilla. Cada corrección es una versión nueva con su autor; un supervisor aprueba.
 */
@Service
public class ReportService {
    private static final Duration MAX_PERIOD = Duration.ofDays(7);

    private final MonitoringContextFacade monitoring;
    private final AccessGuard accessGuard;
    private final AiGateway ai;
    private final ReportRepository reports;
    private final ReportVersionRepository versions;
    private final IncidentRepository incidents;
    private final IncidentEvidenceRepository evidence;
    private final ZoneId zone;
    private final long gapSeconds;
    private final Clock clock = Clock.systemUTC();

    public ReportService(MonitoringContextFacade monitoring, AccessGuard accessGuard, AiGateway ai, ReportRepository reports,
                         ReportVersionRepository versions, IncidentRepository incidents, IncidentEvidenceRepository evidence,
                         ZoneId zone, @Value("${vacty.intelligence.incident.gap-seconds:90}") long gapSeconds) {
        this.monitoring = monitoring;
        this.accessGuard = accessGuard;
        this.ai = ai;
        this.reports = reports;
        this.versions = versions;
        this.incidents = incidents;
        this.evidence = evidence;
        this.zone = zone;
        this.gapSeconds = Math.max(30, gapSeconds);
    }

    /** Informe de una jornada (jornadaId) o de un termo en un periodo (contenedor + from + to, ISO-8601). */
    public ReportView create(Caller caller, Long jornadaId, String contenedor, String from, String to) {
        Instant now = clock.instant();
        Report report;
        JornadaData jornada = null;
        if (jornadaId != null) {
            jornada = monitoring.jornada(jornadaId).orElseThrow(() -> IntelligenceException.notFound("La jornada " + jornadaId + " no existe."));
            accessGuard.requireContainer(caller, jornada.contenedor());
            Instant end = jornada.endedAt() != null ? jornada.endedAt() : now;
            report = new Report(jornada.contenedor(), ScopeType.JORNADA, jornadaId, jornada.startedAt(), end, caller.userId(), now);
        } else {
            String codigo = contenedor == null ? null : contenedor.trim();
            accessGuard.requireContainer(caller, codigo);
            if (!monitoring.containerExists(codigo)) throw IntelligenceException.notFound("El termo " + codigo + " no está registrado.");
            Instant periodTo = to == null || to.isBlank() ? now : parse(to, "to");
            if (periodTo.isAfter(now)) periodTo = now; // no se informa sobre el futuro
            Instant periodFrom = from == null || from.isBlank() ? periodTo.minus(Duration.ofHours(24)) : parse(from, "from");
            if (!periodFrom.isBefore(periodTo)) {
                throw IntelligenceException.invalid("from debe ser anterior a to y a la hora actual.");
            }
            if (Duration.between(periodFrom, periodTo).compareTo(MAX_PERIOD) > 0) {
                throw IntelligenceException.invalid("El periodo puede ser de hasta 7 días. Pida varios informes para periodos más largos.");
            }
            report = new Report(codigo, ScopeType.PERIODO, null, periodFrom, periodTo, caller.userId(), now);
        }

        ReportFacts facts = computeFacts(report, jornada);
        Set<String> metricKeys = facts.metrics().keySet();
        AiResult<ReportNarrativeOutput> result = ai.generate(new AiRequest(AiTask.REPORT_NARRATIVE,
                narrativeFacts(report, facts), caller.userId(), "REPORT", report.getContenedor()), ReportNarrativeOutput.class);

        Map<SectionKey, Section> sections = new EnumMap<>(SectionKey.class);
        List<String> rejected = new ArrayList<>();
        if (result.isOk()) {
            for (ReportNarrativeOutput.Seccion s : result.value().secciones()) {
                Optional<SectionKey> key = NarrativeRules.sectionKey(s.clave());
                if (key.isEmpty() || sections.containsKey(key.get())) continue;
                try {
                    NarrativeRules.validateGenerated(s.texto(), metricKeys, report.getContenedor());
                    sections.put(key.get(), new Section(key.get().name(), key.get().title(), s.texto().strip(),
                            NarrativeRules.knownRefs(s.referencias(), facts.refs()), "IA"));
                } catch (IllegalArgumentException e) {
                    rejected.add(key.get().name() + ": " + e.getMessage());
                }
            }
            if (!rejected.isEmpty()) ai.markRejected(result.interactionId(), "secciones rechazadas: " + String.join("; ", rejected));
        }
        for (SectionKey key : SectionKey.values()) {
            sections.computeIfAbsent(key, k -> new Section(k.name(), k.title(), NarrativeRules.template(k, facts), List.of(), "PLANTILLA"));
        }
        long fromAi = sections.values().stream().filter(s -> "IA".equals(s.generatedBy())).count();
        String generatedBy = fromAi == 0 ? "PLANTILLA" : fromAi == sections.size() ? "IA" : "MIXTO";
        String aiMessage = result.isOk() ? (rejected.isEmpty() ? null : "Algunas secciones de la IA no pasaron la validación y se usó la plantilla.")
                : result.message();

        Report saved = reports.save(report);
        int version = saved.nextVersion(now);
        reports.save(saved);
        versions.save(new ReportVersion(saved.getId(), version, generatedBy, Json.write(facts), Json.write(new ArrayList<>(sections.values())),
                result.model(), result.promptVersion(), result.interactionId(), aiMessage, caller.userId(), null, now));
        return view(saved, version);
    }

    public ReportView get(Caller caller, Long id, Integer version) {
        Report report = load(caller, id);
        return view(report, version == null ? report.getCurrentVersion() : version);
    }

    public List<VersionSummaryView> versions(Caller caller, Long id) {
        load(caller, id);
        return versions.findByReportIdOrderByVersionDesc(id).stream().map(ReportService::versionSummary).toList();
    }

    public record SectionEdit(String key, String text) { }

    /** Corrección del personal: crea una versión nueva (autor = quien corrige). Las secciones no enviadas se conservan. */
    public ReportView update(Caller caller, Long id, List<SectionEdit> edits, String note) {
        if (edits == null || edits.isEmpty()) throw IntelligenceException.invalid("Envíe al menos una sección corregida.");
        Report report = load(caller, id);
        ReportVersion current = versions.findByReportIdAndVersion(id, report.getCurrentVersion())
                .orElseThrow(() -> IntelligenceException.notFound("El informe " + id + " no tiene versiones."));
        ReportFacts facts = facts(current);
        Map<SectionKey, Section> sections = new EnumMap<>(SectionKey.class);
        sections(current).forEach(s -> NarrativeRules.sectionKey(s.key()).ifPresent(k -> sections.put(k, s)));
        for (SectionEdit edit : edits) {
            SectionKey key = NarrativeRules.sectionKey(edit.key())
                    .orElseThrow(() -> IntelligenceException.invalid("Sección desconocida: " + edit.key() + ". Use " + Arrays.toString(SectionKey.values()) + "."));
            try {
                NarrativeRules.validateHuman(edit.text(), facts.metrics().keySet());
            } catch (IllegalArgumentException e) {
                throw IntelligenceException.invalid("Sección " + key.name() + ": " + e.getMessage() + ".");
            }
            Section previous = sections.get(key);
            sections.put(key, new Section(key.name(), key.title(), edit.text().strip(), previous == null ? List.of() : previous.refs(), "USUARIO"));
        }
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (cleanNote != null && cleanNote.length() > 500) throw IntelligenceException.invalid("La nota admite hasta 500 caracteres.");
        Instant now = clock.instant();
        int version = report.nextVersion(now);
        reports.save(report);
        versions.save(new ReportVersion(id, version, "USUARIO", current.getFactsJson(), Json.write(new ArrayList<>(sections.values())),
                null, null, null, null, caller.userId(), cleanNote, now));
        return view(report, version);
    }

    public ReportView approve(Caller caller, Long id) {
        caller.requireSupervisor("aprobar informes");
        Report report = load(caller, id);
        if (report.getStatus() != ReportStatus.APROBADO) {
            report.approve(caller.userId(), clock.instant());
            reports.save(report);
        }
        return view(report, report.getCurrentVersion());
    }

    public List<ReportSummaryView> list(Caller caller, String contenedor) {
        List<Report> found;
        if (contenedor != null && !contenedor.isBlank()) {
            accessGuard.requireContainer(caller, contenedor.trim());
            found = reports.findTop100ByContenedorOrderByCreatedAtDesc(contenedor.trim());
        } else if (caller.supervisor()) {
            found = reports.findTop100ByOrderByCreatedAtDesc();
        } else {
            Set<String> mine = accessGuard.access(caller).containers();
            found = mine.isEmpty() ? List.of() : reports.findTop100ByContenedorInOrderByCreatedAtDesc(mine);
        }
        return found.stream().map(ReportService::summary).toList();
    }

    // ------------------------------------------------------------------ hechos

    private ReportFacts computeFacts(Report report, JornadaData jornada) {
        String contenedor = report.getContenedor();
        Instant from = report.getPeriodFrom();
        Instant to = report.getPeriodTo();
        ContainerRangeData range = monitoring.range(contenedor);
        List<ReadingPoint> readings = monitoring.readings(contenedor, from, to).stream()
                .map(r -> new ReadingPoint(r.temperatura(), r.at())).toList();
        List<AlertRow> alerts = monitoring.alerts(contenedor, from, to).stream()
                .map(a -> new AlertRow("alerta:" + a.id(), a.id(), a.type(), a.severity(), a.status(), a.title(), a.startedAt(), a.resolvedAt()))
                .toList();
        List<Incident> incidentList = incidents.findOverlapping(contenedor, from, to);
        List<IncidentRow> incidentRows = incidentList.stream()
                .map(i -> new IncidentRow("incidente:" + i.getId(), i.getId(), i.getCause().name(), i.getStatus().name(),
                        i.getStartedAt(), i.getEndedAt(), i.getExposedLots(), i.getStatus() == IncidentStatus.REVISADO))
                .toList();
        List<LotRow> lots = monitoring.lotsPresent(contenedor, from, to).stream()
                .map(l -> new LotRow("lote:" + l.lotId(), l.lotId(), l.vaccine(), l.lotNumber(), l.expiryDate(), l.status(),
                        l.registeredAt(), l.closedAt(), l.closeReason()))
                .toList();
        List<ActionRow> actions = incidentList.isEmpty() ? List.of()
                : evidence.findByIncidentIdInAndKindInOrderByObservedAtAsc(
                        incidentList.stream().map(Incident::getId).toList(), List.of(EvidenceKind.ACCION)).stream()
                .map((IncidentEvidence e) -> new ActionRow("incidente:" + e.getIncidentId(), e.getStatement(), e.getObservedAt(),
                        "Expediente del incidente " + e.getIncidentId()))
                .toList();
        List<DoseRow> doses = jornada == null ? List.of()
                : jornada.doses().stream().map(d -> new DoseRow(d.vaccineId(), d.vaccine(), d.doses())).toList();
        return ReportMetricsCalculator.compute(new ReportMetricsCalculator.Input(contenedor,
                jornada == null ? null : jornada.establecimiento(), jornada == null ? null : jornada.id(),
                jornada == null ? null : jornada.observaciones(), from, to, range.minTemp(), range.maxTemp(), readings, alerts,
                incidentRows, lots, doses, actions, gapSeconds, zone));
    }

    /** Hechos para la IA: cifras como claves de marcador y tablas con referencias. Sin nombres ni DNI. */
    private Map<String, Object> narrativeFacts(Report report, ReportFacts facts) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("termo", report.getContenedor());
        m.put("tipo", report.getScopeType().name());
        m.put("marcadoresDisponibles", facts.metrics());
        m.put("alertas", facts.alerts().stream().map(a -> Map.of("ref", a.ref(), "tipo", a.type(), "severidad", a.severity(),
                "estado", a.status(), "titulo", a.title())).toList());
        m.put("incidentes", facts.incidents().stream().map(i -> Map.of("ref", i.ref(), "causa", i.cause(),
                "estadoDeRevision", i.reviewed() ? "REVISADO" : "PENDIENTE_DE_EVALUACION")).toList());
        m.put("lotes", facts.lots().stream().map(l -> Map.of("ref", l.ref(), "vacuna", l.vaccine(), "estado", l.status())).toList());
        m.put("acciones", facts.actions().stream().map(a -> Map.of("ref", a.ref(), "descripcion", a.description())).toList());
        m.put("pendientes", facts.pending());
        m.put("referenciasValidas", facts.refs());
        m.put("secciones", Arrays.stream(SectionKey.values()).map(k -> Map.of("clave", k.name(), "titulo", k.title())).toList());
        return m;
    }

    // ------------------------------------------------------------------ vistas

    private ReportView view(Report report, int versionNumber) {
        ReportVersion version = versions.findByReportIdAndVersion(report.getId(), versionNumber)
                .orElseThrow(() -> IntelligenceException.notFound("El informe " + report.getId() + " no tiene la versión " + versionNumber + "."));
        ReportFacts facts = facts(version);
        List<SectionView> sections = sections(version).stream()
                .sorted(Comparator.comparingInt(s -> NarrativeRules.sectionKey(s.key()).map(Enum::ordinal).orElse(99)))
                .map(s -> new SectionView(s.key(), s.title(), s.text(), NarrativeRules.render(s.text(), facts.metrics()), s.refs(), s.generatedBy()))
                .toList();
        return new ReportView(summary(report), versionSummary(version), sections, facts.metrics(), facts.alerts(), facts.incidents(),
                facts.lots(), facts.doses(), facts.actions(), facts.pending(), facts.readingsTruncated(), IntelligenceTexts.REPORT_DISCLAIMER);
    }

    private static ReportFacts facts(ReportVersion version) {
        return Json.readOr(version.getFactsJson(), new TypeReference<ReportFacts>() { },
                new ReportFacts(Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), false));
    }

    private static List<Section> sections(ReportVersion version) {
        return Json.readOr(version.getSectionsJson(), new TypeReference<List<Section>>() { }, List.of());
    }

    private static ReportSummaryView summary(Report r) {
        return new ReportSummaryView(r.getId(), r.getContenedor(), r.getScopeType().name(), r.getJornadaId(), r.getPeriodFrom(),
                r.getPeriodTo(), r.getStatus().name(), r.getCurrentVersion(), r.getApprovedVersion(), r.getCreatedBy(), r.getCreatedAt(),
                r.getApprovedBy(), r.getApprovedAt());
    }

    private static VersionSummaryView versionSummary(ReportVersion v) {
        return new VersionSummaryView(v.getVersion(), v.getGeneratedBy(), v.getAuthorId(), v.getNote(), v.getModel(),
                v.getPromptVersion(), v.getAiMessage(), v.getCreatedAt());
    }

    private Report load(Caller caller, Long id) {
        if (id == null) throw IntelligenceException.invalid("Indique el informe.");
        Report report = reports.findById(id).orElseThrow(() -> IntelligenceException.notFound("El informe " + id + " no existe."));
        accessGuard.requireContainer(caller, report.getContenedor());
        return report;
    }

    private static Instant parse(String value, String field) {
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw IntelligenceException.invalid(field + " debe ser ISO-8601 UTC, p. ej. 2026-12-02T00:00:00Z.");
        }
    }

    public ZoneId zone() {
        return zone;
    }
}
