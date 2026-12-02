package com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories;

import com.dev.vacfy.intelligence.domain.model.aggregates.IncidentQuestion;
import com.dev.vacfy.intelligence.domain.model.valueobjects.IncidentValues.QuestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IncidentQuestionRepository extends JpaRepository<IncidentQuestion, Long> {
    List<IncidentQuestion> findByIncidentIdOrderByIdAsc(Long incidentId);

    List<IncidentQuestion> findByIncidentIdAndStatusOrderByIdAsc(Long incidentId, QuestionStatus status);
}
