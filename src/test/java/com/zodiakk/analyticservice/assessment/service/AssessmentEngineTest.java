package com.zodiakk.analyticservice.assessment.service;

import com.zodiakk.analyticservice.assessment.repository.AssessmentComponentRepository;
import com.zodiakk.analyticservice.assessment.repository.AssessmentSkillGapRepository;
import com.zodiakk.analyticservice.assessment.repository.CareerAssessmentRepository;
import com.zodiakk.analyticservice.common.exception.TerminalIntegrationException;
import com.zodiakk.analyticservice.common.exception.TransientIntegrationException;
import com.zodiakk.analyticservice.config.MethodologyProperties;
import com.zodiakk.analyticservice.integration.client.CareerClient;
import com.zodiakk.analyticservice.integration.client.EmployeeClient;
import com.zodiakk.analyticservice.integration.client.ProjectClient;
import com.zodiakk.analyticservice.integration.dto.TaskStatisticsDto;
import com.zodiakk.analyticservice.job.repository.AnalyticsJobRepository;
import com.zodiakk.analyticservice.screening.repository.ScreeningResultRepository;
import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssessmentEngineTest {

    @Mock
    private EmployeeClient employeeClient;
    @Mock
    private CareerClient careerClient;
    @Mock
    private ProjectClient projectClient;
    @Mock
    private CareerAssessmentRepository assessmentRepository;
    @Mock
    private AssessmentSkillGapRepository skillGapRepository;
    @Mock
    private AssessmentComponentRepository componentRepository;
    @Mock
    private AnalyticsJobRepository jobRepository;
    @Mock
    private ScreeningResultRepository screeningResultRepository;
    @Mock
    private AssessmentReadinessService readinessService;

    private AssessmentEngine engine;

    @BeforeEach
    void setUp() {
        engine = new AssessmentEngine(
                employeeClient,
                careerClient,
                projectClient,
                new MethodologyProperties(
                        "1.0",
                        new BigDecimal("0.70"),
                        new BigDecimal("0.20"),
                        new BigDecimal("0.10")
                ),
                assessmentRepository,
                skillGapRepository,
                componentRepository,
                jobRepository,
                screeningResultRepository,
                new JsonMapper(),
                readinessService
        );
    }

    @Test
    void loadTaskStatisticsMapsFailures() {
        UUID employeeId = UUID.randomUUID();
        TaskStatisticsDto stats = new TaskStatisticsDto(
                employeeId, LocalDate.now().minusYears(1), LocalDate.now(), 0, Map.of(), Map.of(), 0, Map.of()
        );
        when(projectClient.taskStatistics(any(), any(), any())).thenReturn(stats);
        assertEquals(stats, engine.loadTaskStatistics(employeeId));

        doThrow(notFound()).when(projectClient).taskStatistics(any(), any(), any());
        assertNull(engine.loadTaskStatistics(employeeId));

        doThrow(serverError()).when(projectClient).taskStatistics(any(), any(), any());
        assertThrows(TransientIntegrationException.class, () -> engine.loadTaskStatistics(employeeId));

        doThrow(new RetryableException(
                -1, "timeout", Request.HttpMethod.GET, (Long) null, request("/stats")
        )).when(projectClient).taskStatistics(any(), any(), any());
        assertThrows(TransientIntegrationException.class, () -> engine.loadTaskStatistics(employeeId));

        doThrow(forbidden()).when(projectClient).taskStatistics(any(), any(), any());
        assertThrows(TerminalIntegrationException.class, () -> engine.loadTaskStatistics(employeeId));
    }

    private FeignException.NotFound notFound() {
        return new FeignException.NotFound("missing", request("/stats"), null, Map.of());
    }

    private FeignException.InternalServerError serverError() {
        return new FeignException.InternalServerError("down", request("/stats"), null, Map.of());
    }

    private FeignException.Forbidden forbidden() {
        return new FeignException.Forbidden("denied", request("/stats"), null, Map.of());
    }

    private Request request(String path) {
        return Request.create(Request.HttpMethod.GET, path, Map.of(), null, StandardCharsets.UTF_8, null);
    }
}
