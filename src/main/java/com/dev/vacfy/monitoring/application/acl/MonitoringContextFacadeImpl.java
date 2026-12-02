package com.dev.vacfy.monitoring.application.acl;

import com.dev.vacfy.monitoring.application.internal.commandservices.AlertBroadcaster;
import com.dev.vacfy.monitoring.application.internal.queryservices.ContainerLimitsService;
import com.dev.vacfy.monitoring.domain.model.aggregates.Alert;
import com.dev.vacfy.monitoring.domain.model.aggregates.Jornada;
import com.dev.vacfy.monitoring.domain.model.aggregates.VaccineLot;
import com.dev.vacfy.monitoring.domain.model.aggregates.VaccineProfile;
import com.dev.vacfy.monitoring.domain.model.valueobjects.*;
import com.dev.vacfy.monitoring.domain.services.ContainerAccessService;
import com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextData.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class MonitoringContextFacadeImpl implements MonitoringContextFacade {
    private static final int MAX_TEXT = 500;

    private final ContainerRepository containerRepository;
    private final ReadingRepository readingRepository;
    private final VaccineLotRepository vaccineLotRepository;
    private final VaccineProfileRepository vaccineProfileRepository;
    private final AlertRepository alertRepository;
    private final JornadaRepository jornadaRepository;
    private final ContainerLimitsService containerLimitsService;
    private final ContainerAccessService containerAccessService;
    private final AlertBroadcaster alertBroadcaster;
    private final Clock clock = Clock.systemUTC();

    public MonitoringContextFacadeImpl(ContainerRepository containerRepository, ReadingRepository readingRepository,
                                       VaccineLotRepository vaccineLotRepository, VaccineProfileRepository vaccineProfileRepository,
                                       AlertRepository alertRepository, JornadaRepository jornadaRepository,
                                       ContainerLimitsService containerLimitsService, ContainerAccessService containerAccessService,
                                       AlertBroadcaster alertBroadcaster) {
        this.containerRepository = containerRepository;
        this.readingRepository = readingRepository;
        this.vaccineLotRepository = vaccineLotRepository;
        this.vaccineProfileRepository = vaccineProfileRepository;
        this.alertRepository = alertRepository;
        this.jornadaRepository = jornadaRepository;
        this.containerLimitsService = containerLimitsService;
        this.containerAccessService = containerAccessService;
        this.alertBroadcaster = alertBroadcaster;
    }

    @Override
    public boolean containerExists(String contenedor) {
        return contenedor != null && containerRepository.existsById(contenedor);
    }

    @Override
    public ContainerAccessData access(String userId, boolean supervisor) {
        AccessScope scope = containerAccessService.scope(new Viewer(userId, supervisor));
        return new ContainerAccessData(scope.all(), scope.assignedSince());
    }

    @Override
    public ContainerRangeData range(String contenedor) {
        TemperatureLimits limits = containerLimitsService.get(contenedor);
        return new ContainerRangeData(limits.profileName(), limits.minTemp(), limits.maxTemp(),
                limits.freezeSensitive(), limits.heatSensitive());
    }

    @Override
    public List<ReadingData> readings(String contenedor, Instant from, Instant to) {
        return readingRepository.findTop5000ByContenedorAndReceivedAtBetweenOrderByReceivedAtAsc(contenedor, from, to).stream()
                .map(r -> new ReadingData(r.getTemperatura(), r.getHumedad(), r.getReceivedAt()))
                .toList();
    }

    @Override
    public List<LotData> lotsPresent(String contenedor, Instant from, Instant to) {
        List<VaccineLot> lots = vaccineLotRepository.findPresentBetween(contenedor, from, to);
        if (lots.isEmpty()) return List.of();
        Map<Long, VaccineProfile> vaccines = vaccines(lots.stream().map(VaccineLot::getVaccineId).collect(Collectors.toSet()));
        return lots.stream().map(lot -> {
            VaccineProfile v = vaccines.get(lot.getVaccineId());
            return new LotData(lot.getId(), v == null ? "Vacuna " + lot.getVaccineId() : v.getName(), lot.getLotNumber(),
                    lot.getExpiryDate() == null ? null : lot.getExpiryDate().toString(), lot.getStatus().name(),
                    lot.getRegisteredAt(), lot.getClosedAt(), lot.getCloseReason(),
                    v == null ? null : v.getMinTemp(), v == null ? null : v.getMaxTemp(),
                    v != null && v.isFreezeSensitive(), v != null && v.isHeatSensitive());
        }).toList();
    }

    @Override
    public Optional<AlertData> alert(Long alertId) {
        return alertId == null ? Optional.empty() : alertRepository.findById(alertId).map(MonitoringContextFacadeImpl::toData);
    }

    @Override
    public List<AlertData> alerts(String contenedor, Instant from, Instant to) {
        return alertRepository.findOverlapping(contenedor, from, to).stream().map(MonitoringContextFacadeImpl::toData).toList();
    }

    @Override
    public Optional<JornadaData> jornada(Long jornadaId) {
        if (jornadaId == null) return Optional.empty();
        return jornadaRepository.findById(jornadaId).map(this::toData);
    }

    @Override
    public boolean openForecastAdvisory(String contenedor, String title, String message, Double temperature) {
        if (findOpenAdvisory(contenedor).isPresent()) return false;
        List<AffectedLot> lots = containerLimitsService.get(contenedor).lots().stream()
                .map(l -> l.lot().toAffected()).toList();
        Alert alert = new Alert(contenedor, AlertType.RISK_FORECAST, AlertSeverity.WARNING, temperature,
                truncate(title, 160), truncate(message, MAX_TEXT), lots, null, clock.instant());
        alertBroadcaster.opened(alertRepository.save(alert));
        return true;
    }

    @Override
    public boolean resolveForecastAdvisory(String contenedor, String message) {
        Optional<Alert> open = findOpenAdvisory(contenedor);
        if (open.isEmpty()) return false;
        Alert alert = open.get();
        alert.resolve(truncate(message, MAX_TEXT), clock.instant());
        alertBroadcaster.updated(alertRepository.save(alert));
        return true;
    }

    @Override
    public boolean hasOpenForecastAdvisory(String contenedor) {
        return findOpenAdvisory(contenedor).isPresent();
    }

    // ---------------------------------------------------------------------------------------------

    private Optional<Alert> findOpenAdvisory(String contenedor) {
        return alertRepository.findFirstByContenedorAndTypeAndStatusInOrderByStartedAtDesc(
                contenedor, AlertType.RISK_FORECAST, AlertStatus.OPEN);
    }

    private Map<Long, VaccineProfile> vaccines(Set<Long> ids) {
        return vaccineProfileRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(VaccineProfile::getId, Function.identity()));
    }

    private JornadaData toData(Jornada j) {
        Map<Long, VaccineProfile> vaccines = vaccines(j.getDoses().stream().map(JornadaDose::getVaccineId).collect(Collectors.toSet()));
        List<DoseData> doses = j.getDoses().stream()
                .map(d -> new DoseData(d.getVaccineId(),
                        vaccines.containsKey(d.getVaccineId()) ? vaccines.get(d.getVaccineId()).getName() : "Vacuna " + d.getVaccineId(),
                        d.getDoses()))
                .toList();
        return new JornadaData(j.getId(), j.getContenedor(), j.getEstablecimiento(), j.getResponsableId(), j.getStatus().name(),
                j.getStartedAt(), j.getEndedAt(), j.getObservaciones(), doses);
    }

    private static AlertData toData(Alert a) {
        String title = a.getTitle() != null ? a.getTitle()
                : com.dev.vacfy.monitoring.domain.services.AlertTexts.fallbackTitle(a.getType(), a.getContenedor());
        return new AlertData(a.getId(), a.getContenedor(), a.getType().name(), a.getSeverity().name(), a.getStatus().name(),
                title, a.getMessage(), a.getTriggerValue(), a.getMinValue(), a.getMaxValue(),
                a.getStartedAt(), a.getResolvedAt(), a.getResolutionMessage());
    }

    private static String truncate(String text, int max) {
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
