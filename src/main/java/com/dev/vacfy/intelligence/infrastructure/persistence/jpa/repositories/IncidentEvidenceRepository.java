package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentEvidence;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.EvidenceKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface IncidentEvidenceRepository extends JpaRepository<IncidentEvidence, Long> {
    List<IncidentEvidence> findByIncidentIdOrderByIdAsc(Long incidentId);

    Optional<IncidentEvidence> findFirstByIncidentIdAndFactKey(Long incidentId, String factKey);

    boolean existsByIncidentIdAndClientId(Long incidentId, String clientId);

    List<IncidentEvidence> findByIncidentIdInAndKindInOrderByObservedAtAsc(Collection<Long> incidentIds, Collection<EvidenceKind> kinds);
}
