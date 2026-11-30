package com.zodiakk.analyticservice.assessment.controller;

import com.zodiakk.analyticservice.assessment.dto.request.action.EmployeeRecommendationRequestDto;
import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;
import com.zodiakk.analyticservice.assessment.service.AssessmentQueryService;
import com.zodiakk.analyticservice.common.constants.SecurityConstants;
import com.zodiakk.analyticservice.common.enums.AnalyticsJobStatus;
import com.zodiakk.analyticservice.common.enums.AnalyticsJobType;
import com.zodiakk.analyticservice.common.exception.AssessmentNotFoundException;
import com.zodiakk.analyticservice.integration.client.EmployeeClient;
import com.zodiakk.analyticservice.integration.dto.EmployeeAccessScopeDto;
import com.zodiakk.analyticservice.integration.dto.EmployeeLookupItemDto;
import com.zodiakk.analyticservice.job.dto.AssessmentJobParameters;
import com.zodiakk.analyticservice.job.dto.RecommendationJobParameters;
import com.zodiakk.analyticservice.job.entity.AnalyticsJob;
import com.zodiakk.analyticservice.job.service.AnalyticsJobService;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import com.zodiakk.analyticservice.security.principal.CurrentUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssessmentControllerRecommendationTest {

    @Mock
    private AnalyticsJobService jobService;

    @Mock
    private AssessmentQueryService assessmentQueryService;

    @Mock
    private EmployeeClient employeeClient;

    private AnalyticsAccessService accessService;

    private AssessmentController controller;

    @BeforeEach
    void setUp() {
        accessService = new AnalyticsAccessService(employeeClient);
        controller = new AssessmentController(jobService, assessmentQueryService, accessService);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void hrAdminAndManagerReceiveARecommendationJob() {
        UUID employeeId = UUID.randomUUID();
        UUID assessmentId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        UUID gradeId = UUID.randomUUID();
        CareerAssessment owned = CareerAssessment.builder().id(assessmentId).employeeId(employeeId).build();
        when(assessmentQueryService.assessmentOwnedBy(assessmentId, employeeId)).thenReturn(owned);
        when(jobService.create(eq(AnalyticsJobType.GENERATE_RECOMMENDATIONS), any(), any(), any()))
                .thenReturn(pendingJob());

        authenticate(SecurityConstants.HR_AUTHORITY);
        var hr = controller.recommendations(employeeId, "hr-key", request(positionId, gradeId, assessmentId));
        assertEquals(HttpStatus.ACCEPTED, hr.getStatusCode());

        authenticate(SecurityConstants.ADMIN_AUTHORITY);
        var admin = controller.recommendations(employeeId, "admin-key", request(positionId, gradeId, assessmentId));
        assertEquals(HttpStatus.ACCEPTED, admin.getStatusCode());
        assertTrue(admin.getBody().getStatusUrl().startsWith("/api/v1/analytics/jobs/"));

        UUID userId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        authenticate(SecurityConstants.MANAGER_AUTHORITY, userId);
        when(employeeClient.employeeByUser(userId)).thenReturn(employee(managerId));
        when(employeeClient.accessScope(employeeId, managerId))
                .thenReturn(new EmployeeAccessScopeDto(employeeId, managerId, false, true, true));
        var manager = controller.recommendations(employeeId, null, request(positionId, gradeId, assessmentId));
        assertEquals(HttpStatus.ACCEPTED, manager.getStatusCode());

        ArgumentCaptor<RecommendationJobParameters> parameters = ArgumentCaptor.forClass(RecommendationJobParameters.class);
        verify(jobService).create(
                eq(AnalyticsJobType.GENERATE_RECOMMENDATIONS),
                eq(userId),
                isNull(),
                parameters.capture()
        );
        assertEquals(assessmentId, parameters.getValue().assessmentId());
    }

    @Test
    void employeeAndUnrelatedManagerAreDenied() {
        UUID employeeId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID self = UUID.randomUUID();
        authenticate(SecurityConstants.EMPLOYEE_AUTHORITY, userId);
        when(employeeClient.employeeByUser(userId)).thenReturn(employee(self));

        assertThrows(AccessDeniedException.class, () -> controller.recommendations(
                employeeId, null, request(UUID.randomUUID(), UUID.randomUUID(), null)));

        UUID managerUserId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        authenticate(SecurityConstants.MANAGER_AUTHORITY, managerUserId);
        when(employeeClient.employeeByUser(managerUserId)).thenReturn(employee(managerId));
        when(employeeClient.accessScope(employeeId, managerId))
                .thenReturn(new EmployeeAccessScopeDto(employeeId, managerId, false, false, true));

        assertThrows(AccessDeniedException.class, () -> controller.recommendations(
                employeeId, null, request(UUID.randomUUID(), UUID.randomUUID(), null)));
        verify(jobService, never()).create(any(), any(), any(), any());
    }

    @Test
    void foreignAssessmentIdIsNotFound() {
        UUID employeeId = UUID.randomUUID();
        UUID assessmentId = UUID.randomUUID();
        authenticate(SecurityConstants.HR_AUTHORITY);
        when(assessmentQueryService.assessmentOwnedBy(assessmentId, employeeId))
                .thenThrow(new AssessmentNotFoundException(assessmentId));

        assertThrows(AssessmentNotFoundException.class, () -> controller.recommendations(
                employeeId, "key", request(UUID.randomUUID(), UUID.randomUUID(), assessmentId)));
        verify(jobService, never()).create(any(), any(), any(), any());
    }

    @Test
    void missingAssessmentStartsCareerAssessmentWithRecommendations() {
        UUID employeeId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        UUID gradeId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        authenticate(SecurityConstants.HR_AUTHORITY, userId);
        when(assessmentQueryService.latestForTarget(employeeId, positionId, gradeId)).thenReturn(Optional.empty());
        when(jobService.create(eq(AnalyticsJobType.CAREER_ASSESSMENT), eq(userId), eq("idem"), any()))
                .thenReturn(pendingJob());

        var response = controller.recommendations(employeeId, "idem", request(positionId, gradeId, null));

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        ArgumentCaptor<AssessmentJobParameters> parameters = ArgumentCaptor.forClass(AssessmentJobParameters.class);
        verify(jobService).create(eq(AnalyticsJobType.CAREER_ASSESSMENT), eq(userId), eq("idem"), parameters.capture());
        assertEquals(employeeId, parameters.getValue().employeeId());
        assertEquals(positionId, parameters.getValue().targetPositionId());
        assertEquals(gradeId, parameters.getValue().targetGradeId());
        assertTrue(parameters.getValue().generateRecommendations());
    }

    @Test
    void latestMatchingAssessmentIsReused() {
        UUID employeeId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        UUID gradeId = UUID.randomUUID();
        UUID assessmentId = UUID.randomUUID();
        authenticate(SecurityConstants.ADMIN_AUTHORITY);
        when(assessmentQueryService.latestForTarget(employeeId, positionId, gradeId))
                .thenReturn(Optional.of(CareerAssessment.builder().id(assessmentId).employeeId(employeeId).build()));
        when(jobService.create(eq(AnalyticsJobType.GENERATE_RECOMMENDATIONS), any(), any(), any()))
                .thenReturn(pendingJob());

        assertEquals(HttpStatus.ACCEPTED, controller.recommendations(
                employeeId, null, request(positionId, gradeId, null)).getStatusCode());

        ArgumentCaptor<RecommendationJobParameters> parameters = ArgumentCaptor.forClass(RecommendationJobParameters.class);
        verify(jobService).create(eq(AnalyticsJobType.GENERATE_RECOMMENDATIONS), any(), isNull(), parameters.capture());
        assertEquals(assessmentId, parameters.getValue().assessmentId());
    }

    private EmployeeRecommendationRequestDto request(UUID positionId, UUID gradeId, UUID assessmentId) {
        return EmployeeRecommendationRequestDto.builder()
                .targetPositionId(positionId)
                .targetGradeId(gradeId)
                .assessmentId(assessmentId)
                .build();
    }

    private EmployeeLookupItemDto employee(UUID id) {
        return new EmployeeLookupItemDto(id, "Employee", true, null, null, null);
    }

    private AnalyticsJob pendingJob() {
        return AnalyticsJob.builder().id(UUID.randomUUID()).status(AnalyticsJobStatus.PENDING).build();
    }

    private void authenticate(String role) {
        authenticate(role, UUID.randomUUID());
    }

    private void authenticate(String role, UUID userId) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                CurrentUser.builder().userId(userId).role(role).email("a@b.c").build(),
                null
        ));
    }
}
