package com.zodiakk.analyticservice.dashboard.service;

import com.zodiakk.analyticservice.assessment.entity.AssessmentSkillGap;
import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;
import com.zodiakk.analyticservice.assessment.repository.AssessmentSkillGapRepository;
import com.zodiakk.analyticservice.assessment.repository.CareerAssessmentRepository;
import com.zodiakk.analyticservice.common.enums.DataQualityStatus;
import com.zodiakk.analyticservice.integration.client.EmployeeClient;
import com.zodiakk.analyticservice.integration.dto.ReferenceLookupDto;
import com.zodiakk.analyticservice.projection.repository.EmployeeActivityAggregateRepository;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(DashboardServiceCacheTest.Config.class)
class DashboardServiceCacheTest {

    @Autowired
    private DashboardService service;

    @Autowired
    private CareerAssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentSkillGapRepository skillGapRepository;

    @Autowired
    private AnalyticsAccessService accessService;

    @Autowired
    private EmployeeClient employeeClient;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void resetMocks() {
        reset(assessmentRepository, skillGapRepository, accessService, employeeClient);
        cacheManager.getCache("dashboards").clear();
    }

    @Test
    void nullCatalogBodyIsNotCached() {
        UUID employeeId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        CareerAssessment assessment = assessment(employeeId);
        when(accessService.visibleEmployeeIds()).thenReturn(List.of(employeeId));
        when(assessmentRepository.findLatestFreshByEmployeeIdIn(List.of(employeeId))).thenReturn(List.of(assessment));
        when(skillGapRepository.findAllByAssessmentIdInAndRequirementMetFalse(any())).thenReturn(List.of(
                AssessmentSkillGap.builder().assessmentId(assessment.getId()).skillId(skillId).requirementMet(false).build()
        ));
        when(employeeClient.skills(any())).thenReturn(null);

        assertNull(service.overview().topDeficitSkillName());
        assertFalse(service.catalogLookupFailed());
        assertNull(service.overview().topDeficitSkillName());

        verify(employeeClient, times(2)).skills(any());
    }

    @Test
    void namedCatalogResponseIsCached() {
        UUID employeeId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        CareerAssessment assessment = assessment(employeeId);
        when(accessService.visibleEmployeeIds()).thenReturn(List.of(employeeId));
        when(assessmentRepository.findLatestFreshByEmployeeIdIn(List.of(employeeId))).thenReturn(List.of(assessment));
        when(skillGapRepository.findAllByAssessmentIdInAndRequirementMetFalse(any())).thenReturn(List.of(
                AssessmentSkillGap.builder().assessmentId(assessment.getId()).skillId(skillId).requirementMet(false).build()
        ));
        when(employeeClient.skills(any())).thenReturn(new ReferenceLookupDto(List.of(
                new ReferenceLookupDto.Item(skillId, "Kafka", true)
        )));

        assertEquals("Kafka", service.overview().topDeficitSkillName());
        assertEquals("Kafka", service.overview().topDeficitSkillName());
        assertFalse(service.catalogLookupFailed());

        verify(employeeClient, times(1)).skills(any());
    }

    private CareerAssessment assessment(UUID employeeId) {
        return CareerAssessment.builder()
                .id(UUID.randomUUID())
                .employeeId(employeeId)
                .skillScore(new BigDecimal("0.80"))
                .totalScore(new BigDecimal("0.80"))
                .dataQualityStatus(DataQualityStatus.COMPLETE)
                .mandatoryRequirementsMet(true)
                .isStale(false)
                .calculatedAt(OffsetDateTime.now(ZoneOffset.UTC))
                .build();
    }

    @Configuration
    @EnableCaching
    static class Config {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager("dashboards");
        }

        @Bean
        CareerAssessmentRepository assessmentRepository() {
            return mock(CareerAssessmentRepository.class);
        }

        @Bean
        AssessmentSkillGapRepository skillGapRepository() {
            return mock(AssessmentSkillGapRepository.class);
        }

        @Bean
        EmployeeActivityAggregateRepository aggregateRepository() {
            return mock(EmployeeActivityAggregateRepository.class);
        }

        @Bean
        AnalyticsAccessService accessService() {
            return mock(AnalyticsAccessService.class);
        }

        @Bean
        EmployeeClient employeeClient() {
            return mock(EmployeeClient.class);
        }

        @Bean
        DashboardService dashboardService(
                CareerAssessmentRepository assessmentRepository,
                AssessmentSkillGapRepository skillGapRepository,
                EmployeeActivityAggregateRepository aggregateRepository,
                AnalyticsAccessService accessService,
                EmployeeClient employeeClient
        ) {
            return new DashboardService(
                    assessmentRepository,
                    skillGapRepository,
                    aggregateRepository,
                    accessService,
                    employeeClient
            );
        }
    }
}
