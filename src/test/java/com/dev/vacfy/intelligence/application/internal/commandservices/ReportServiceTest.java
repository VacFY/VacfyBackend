package com.dev.vacfy.intelligence.application.internal.commandservices;

import com.dev.vacfy.intelligence.application.internal.outboundservices.ai.AiGateway;
import com.dev.vacfy.intelligence.domain.exceptions.IntelligenceException;
import com.dev.vacfy.intelligence.domain.model.valueobjects.Caller;
import com.dev.vacfy.intelligence.infrastructure.persistence.jpa.repositories.*;
import com.dev.vacfy.monitoring.interfaces.acl.MonitoringContextFacade;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportServiceTest {
    private final MonitoringContextFacade monitoring = mock(MonitoringContextFacade.class);
    private final AiGateway ai = mock(AiGateway.class);
    private final ReportService service = new ReportService(monitoring, mock(AccessGuard.class), ai, mock(ReportRepository.class),
            mock(ReportVersionRepository.class), mock(IncidentRepository.class), mock(IncidentEvidenceRepository.class),
            ZoneId.of("America/Lima"), 90);
    private final Caller nurse = new Caller("u1", false);

    @Test
    void aPeriodThatStartsInTheFutureIsRejected() {
        when(monitoring.containerExists("001")).thenReturn(true);
        Instant later = Instant.now().plus(Duration.ofHours(2));
        IntelligenceException e = assertThrows(IntelligenceException.class,
                () -> service.create(nurse, null, "001", later.toString(), later.plus(Duration.ofHours(8)).toString()));
        assertEquals(IntelligenceException.Kind.INVALID, e.getKind());
        verifyNoInteractions(ai);
    }

    @Test
    void periodsLongerThanSevenDaysAreRejected() {
        when(monitoring.containerExists("001")).thenReturn(true);
        Instant to = Instant.now().minus(Duration.ofHours(1));
        assertThrows(IntelligenceException.class,
                () -> service.create(nurse, null, "001", to.minus(Duration.ofDays(8)).toString(), to.toString()));
        verifyNoInteractions(ai);
    }
}
