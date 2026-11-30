package com.zodiakk.analyticservice.screening.service;

import com.zodiakk.analyticservice.common.exception.JobNotFoundException;
import com.zodiakk.analyticservice.common.exception.ScreeningNotFoundException;
import com.zodiakk.analyticservice.job.entity.AnalyticsJob;
import com.zodiakk.analyticservice.job.repository.AnalyticsJobRepository;
import com.zodiakk.analyticservice.job.service.AnalyticsJobService;
import com.zodiakk.analyticservice.screening.entity.ScreeningResult;
import com.zodiakk.analyticservice.screening.entity.TalentScreening;
import com.zodiakk.analyticservice.screening.repository.ScreeningResultRepository;
import com.zodiakk.analyticservice.screening.repository.TalentScreeningRepository;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScreeningQueryServiceTest {

    @Mock
    private TalentScreeningRepository screeningRepository;

    @Mock
    private ScreeningResultRepository resultRepository;

    @Mock
    private AnalyticsJobRepository jobRepository;

    @Mock
    private AnalyticsJobService jobService;

    @Mock
    private AnalyticsAccessService accessService;

    @InjectMocks
    private ScreeningQueryService service;

    @Test
    void throwsWhenScreeningOrJobIsMissing() {
        UUID screeningId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.empty());
        assertThrows(ScreeningNotFoundException.class, () -> service.get(screeningId));
        assertThrows(ScreeningNotFoundException.class, () -> service.results(screeningId, 0, 10));
        assertThrows(ScreeningNotFoundException.class, () -> service.result(screeningId, UUID.randomUUID()));

        when(screeningRepository.findAllByJobId(jobId)).thenReturn(List.of());
        assertThrows(JobNotFoundException.class, () -> service.byJob(jobId));

        when(jobRepository.findById(jobId)).thenReturn(Optional.empty());
        assertThrows(JobNotFoundException.class, () -> service.internalByJob(jobId));
    }

    @Test
    void mapsExistingScreening() {
        UUID screeningId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        TalentScreening screening = TalentScreening.builder()
                .id(screeningId)
                .jobId(jobId)
                .status(com.zodiakk.analyticservice.common.enums.ScreeningStatus.COMPLETED)
                .candidateCount(0)
                .evaluatedCount(0)
                .failedCount(0)
                .build();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.of(screening));
        when(resultRepository.findAllByScreeningIdOrderByRankAsc(screeningId)).thenReturn(List.of());
        when(accessService.isHrOrAdmin()).thenReturn(true);

        assertEquals(screeningId, service.get(screeningId).getId());
        when(screeningRepository.findAll(org.springframework.data.domain.PageRequest.of(0, 10)))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(screening)));
        assertEquals(1, service.list(0, 10).getTotalElements());
        assertEquals(0, service.results(screeningId, 0, 10).getTotalElements());

        when(jobRepository.findById(jobId)).thenReturn(Optional.of(AnalyticsJob.builder().id(jobId).parameters("{}").build()));
        when(jobService.read(org.mockito.ArgumentMatchers.eq("{}"), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new com.zodiakk.analyticservice.job.dto.ScreeningJobParameters(
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        List.of(), UUID.randomUUID(), "HR", "ALL"
                ));
        when(screeningRepository.findAllByJobId(jobId)).thenReturn(List.of(screening));
        assertEquals(jobId, service.internalByJob(jobId).jobId());
    }

    @Test
    void rejectsAForeignScreeningResult() {
        UUID screeningId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.of(TalentScreening.builder().id(screeningId).build()));
        when(resultRepository.findByScreeningIdAndEmployeeId(screeningId, employeeId))
                .thenReturn(Optional.of(ScreeningResult.builder().employeeId(employeeId).build()));
        doThrow(new org.springframework.security.access.AccessDeniedException("Нет доступа"))
                .when(accessService).requireSelfOrManager(employeeId);

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.result(screeningId, employeeId));
    }

    @Test
    void allowsAnEmployeeToReadOwnScreeningResult() {
        UUID screeningId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.of(TalentScreening.builder().id(screeningId).build()));
        when(resultRepository.findByScreeningIdAndEmployeeId(screeningId, employeeId))
                .thenReturn(Optional.of(ScreeningResult.builder().employeeId(employeeId).build()));

        assertEquals(employeeId, service.result(screeningId, employeeId).getEmployeeId());
        org.mockito.Mockito.verify(accessService).requireSelfOrManager(employeeId);
        org.mockito.Mockito.verify(accessService, org.mockito.Mockito.never()).visibleEmployeeIds();
    }

    @Test
    void managerReadsOnlySubordinateRowsOfAReserveScreening() {
        UUID screeningId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID own = UUID.randomUUID();
        UUID foreign = UUID.randomUUID();
        TalentScreening screening = TalentScreening.builder()
                .id(screeningId)
                .jobId(jobId)
                .reserveId(UUID.randomUUID())
                .status(com.zodiakk.analyticservice.common.enums.ScreeningStatus.COMPLETED)
                .candidateCount(2)
                .evaluatedCount(2)
                .failedCount(0)
                .build();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.of(screening));
        when(screeningRepository.findAllByJobId(jobId)).thenReturn(List.of(screening));
        when(accessService.isHrOrAdmin()).thenReturn(false);
        when(accessService.isManager()).thenReturn(true);
        when(accessService.visibleEmployeeIds()).thenReturn(List.of(own));
        when(resultRepository.findAllByScreeningIdOrderByRankAsc(screeningId)).thenReturn(List.of(
                ScreeningResult.builder().employeeId(foreign).build(),
                ScreeningResult.builder().employeeId(own).build()
        ));

        assertEquals(List.of(own), service.results(screeningId, 0, 10).getContent().stream()
                .map(com.zodiakk.analyticservice.screening.dto.response.ScreeningResultResponseDto::getEmployeeId)
                .toList());
        assertEquals(List.of(own), service.byJob(jobId).getResults().stream()
                .map(com.zodiakk.analyticservice.screening.dto.response.ScreeningResultResponseDto::getEmployeeId)
                .toList());
    }

    @Test
    void managerCannotReadScoresForAScreeningWithoutAReserve() {
        UUID screeningId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        TalentScreening screening = TalentScreening.builder().id(screeningId).jobId(jobId).build();
        when(screeningRepository.findById(screeningId)).thenReturn(Optional.of(screening));
        when(screeningRepository.findAllByJobId(jobId)).thenReturn(List.of(screening));
        when(accessService.isHrOrAdmin()).thenReturn(false);
        doThrow(new org.springframework.security.access.AccessDeniedException("Недостаточно прав"))
                .when(accessService).requireHrOrAdmin();

        assertThrows(org.springframework.security.access.AccessDeniedException.class,
                () -> service.results(screeningId, 0, 10));
        assertThrows(org.springframework.security.access.AccessDeniedException.class, () -> service.byJob(jobId));
    }

    @Test
    void adminCanReadScreeningResultsWithoutAManagerRole() {
        UUID jobId = UUID.randomUUID();
        UUID screeningId = UUID.randomUUID();
        TalentScreening screening = TalentScreening.builder()
                .id(screeningId)
                .jobId(jobId)
                .status(com.zodiakk.analyticservice.common.enums.ScreeningStatus.COMPLETED)
                .candidateCount(0)
                .evaluatedCount(0)
                .failedCount(0)
                .build();
        when(screeningRepository.findAllByJobId(jobId)).thenReturn(List.of(screening));
        when(accessService.isHrOrAdmin()).thenReturn(true);
        when(resultRepository.findAllByScreeningIdOrderByRankAsc(screeningId)).thenReturn(List.of());

        assertEquals(screeningId, service.byJob(jobId).getId());
    }
}
