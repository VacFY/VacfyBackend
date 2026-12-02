package com.dev.vacfy.monitoring.application.internal.commandservices;

import com.dev.vacfy.monitoring.domain.exceptions.ConflictException;
import com.dev.vacfy.monitoring.domain.exceptions.ForbiddenException;
import com.dev.vacfy.monitoring.domain.exceptions.InvalidDataException;
import com.dev.vacfy.monitoring.domain.exceptions.ResourceNotFoundException;
import com.dev.vacfy.monitoring.domain.model.aggregates.Jornada;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaDose;
import com.dev.vacfy.monitoring.domain.model.valueobjects.JornadaStatus;
import com.dev.vacfy.monitoring.domain.model.valueobjects.Viewer;
import com.dev.vacfy.monitoring.domain.services.ContainerAccessService;
import com.dev.vacfy.monitoring.domain.services.JornadaService;
import com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories.ContainerRepository;
import com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories.JornadaRepository;
import com.dev.vacfy.monitoring.infrastructure.persistence.jpa.repositories.VaccineProfileRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class JornadaServiceImpl implements JornadaService {
    private static final int MAX_ESTABLECIMIENTO = 150;
    private static final int MAX_OBSERVACIONES = 1000;
    private static final int MAX_DOSES_PER_VACCINE = 10_000;

    private final JornadaRepository jornadaRepository;
    private final ContainerRepository containerRepository;
    private final VaccineProfileRepository vaccineProfileRepository;
    private final ContainerAccessService containerAccessService;
    private final Clock clock = Clock.systemUTC();

    public JornadaServiceImpl(JornadaRepository jornadaRepository, ContainerRepository containerRepository,
                              VaccineProfileRepository vaccineProfileRepository, ContainerAccessService containerAccessService) {
        this.jornadaRepository = jornadaRepository;
        this.containerRepository = containerRepository;
        this.vaccineProfileRepository = vaccineProfileRepository;
        this.containerAccessService = containerAccessService;
    }

    @Override
    public Jornada open(Viewer viewer, String contenedor, String establecimiento) {
        String codigo = required(contenedor, "Indique el termo (contenedor).");
        String lugar = required(establecimiento, "Indique el establecimiento de salud.");
        if (lugar.length() > MAX_ESTABLECIMIENTO) {
            throw new InvalidDataException("El establecimiento admite hasta " + MAX_ESTABLECIMIENTO + " caracteres.");
        }
        requireAccess(viewer, codigo);
        if (!containerRepository.existsById(codigo)) {
            throw new ResourceNotFoundException("El termo " + codigo + " no está registrado.");
        }
        jornadaRepository.findFirstByContenedorAndStatus(codigo, JornadaStatus.ABIERTA).ifPresent(open -> {
            throw new ConflictException("El termo " + codigo + " ya tiene una jornada abierta (id " + open.getId()
                    + "). Ciérrela antes de abrir otra.");
        });
        return jornadaRepository.save(new Jornada(codigo, lugar, viewer.userId(), clock.instant()));
    }

    @Override
    public Jornada close(Viewer viewer, Long jornadaId, List<JornadaDose> doses, String observaciones) {
        Jornada jornada = get(viewer, jornadaId);
        if (!jornada.isOpen()) throw new ConflictException("La jornada " + jornadaId + " ya está cerrada.");
        if (!viewer.supervisor() && !jornada.getResponsableId().equals(viewer.userId())) {
            throw new ForbiddenException("Solo quien abrió la jornada o un supervisor puede cerrarla.");
        }
        List<JornadaDose> clean = validateDoses(doses);
        String notes = observaciones == null || observaciones.isBlank() ? null : observaciones.trim();
        if (notes != null && notes.length() > MAX_OBSERVACIONES) {
            throw new InvalidDataException("Las observaciones admiten hasta " + MAX_OBSERVACIONES + " caracteres.");
        }
        jornada.close(clean, notes, clock.instant());
        return jornadaRepository.save(jornada);
    }

    @Override
    public Jornada get(Viewer viewer, Long jornadaId) {
        Jornada jornada = jornadaRepository.findById(jornadaId)
                .orElseThrow(() -> new ResourceNotFoundException("La jornada " + jornadaId + " no existe."));
        requireAccess(viewer, jornada.getContenedor());
        return jornada;
    }

    @Override
    public List<Jornada> list(Viewer viewer, String contenedor) {
        if (contenedor != null && !contenedor.isBlank()) {
            requireAccess(viewer, contenedor.trim());
            return jornadaRepository.findTop100ByContenedorOrderByStartedAtDesc(contenedor.trim());
        }
        if (viewer.supervisor()) return jornadaRepository.findTop100ByOrderByStartedAtDesc();
        List<String> mine = containerAccessService.visibleContainers(viewer);
        return mine.isEmpty() ? List.of() : jornadaRepository.findTop100ByContenedorInOrderByStartedAtDesc(mine);
    }

    private List<JornadaDose> validateDoses(List<JornadaDose> doses) {
        if (doses == null || doses.isEmpty()) return List.of();
        Set<Long> seen = new HashSet<>();
        for (JornadaDose dose : doses) {
            if (dose.getVaccineId() == null) throw new InvalidDataException("Cada registro de dosis necesita la vacuna (vaccineId).");
            if (!seen.add(dose.getVaccineId())) {
                throw new InvalidDataException("La vacuna " + dose.getVaccineId() + " está repetida: sume sus dosis en una sola fila.");
            }
            if (dose.getDoses() == null || dose.getDoses() < 0 || dose.getDoses() > MAX_DOSES_PER_VACCINE) {
                throw new InvalidDataException("Las dosis de la vacuna " + dose.getVaccineId() + " deben estar entre 0 y "
                        + MAX_DOSES_PER_VACCINE + ".");
            }
        }
        if (vaccineProfileRepository.findAllById(seen).size() != seen.size()) {
            throw new InvalidDataException("Alguna vacuna de las dosis no existe en el catálogo.");
        }
        return List.copyOf(doses);
    }

    private void requireAccess(Viewer viewer, String contenedor) {
        if (!containerAccessService.canSee(viewer, contenedor)) {
            throw new ForbiddenException("No tiene acceso al termo " + contenedor + ": vincúlelo primero con su clave.");
        }
    }

    private static String required(String value, String message) {
        if (value == null || value.isBlank()) throw new InvalidDataException(message);
        return value.trim();
    }
}
