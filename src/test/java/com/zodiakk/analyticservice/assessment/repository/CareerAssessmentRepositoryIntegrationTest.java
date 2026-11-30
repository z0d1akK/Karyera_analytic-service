package com.zodiakk.analyticservice.assessment.repository;

import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;
import com.zodiakk.analyticservice.common.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CareerAssessmentRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private CareerAssessmentRepository assessmentRepository;

    @Test
    void latestFreshPrefersHigherIdWhenCalculatedAtTies() {
        UUID employeeId = UUID.randomUUID();
        OffsetDateTime calculatedAt = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        UUID lowerId = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID higherId = UUID.fromString("ffffffff-ffff-4fff-bfff-ffffffffffff");
        insertAssessment(lowerId, employeeId, calculatedAt);
        insertAssessment(higherId, employeeId, calculatedAt);

        List<CareerAssessment> latest = assessmentRepository.findLatestFresh();
        assertThat(latest).extracting(CareerAssessment::getId).containsExactly(higherId);

        List<CareerAssessment> scoped = assessmentRepository.findLatestFreshByEmployeeIdIn(List.of(employeeId));
        assertThat(scoped).extracting(CareerAssessment::getId).containsExactly(higherId);
    }

    private void insertAssessment(UUID assessmentId, UUID employeeId, OffsetDateTime calculatedAt) {
        UUID jobId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO analytics_jobs (
                    id, job_type, status, requested_by, parameters, attempts, max_attempts, version, created_at
                ) VALUES (?, 'CAREER_ASSESSMENT', 'COMPLETED', ?, CAST('{}' AS jsonb), 1, 3, 0, CURRENT_TIMESTAMP)
                """, jobId, UUID.randomUUID());
        jdbcTemplate.update("""
                INSERT INTO career_assessments (
                    id, job_id, employee_id, target_position_id, target_grade_id, requirement_id,
                    requirement_revision, methodology_version, skill_score, total_score,
                    mandatory_requirements_met, data_quality_status, input_snapshot, input_hash,
                    is_stale, calculated_at, created_at
                ) VALUES (
                    ?, ?, ?, ?, ?, ?, 1, '1.0', 0.50, 0.50, true, 'COMPLETE', CAST('{}' AS jsonb),
                    'hash', false, ?, CURRENT_TIMESTAMP
                )
                """,
                assessmentId,
                jobId,
                employeeId,
                POSITION_ID,
                GRADE_ID,
                REQUIREMENT_ID,
                calculatedAt
        );
    }
}
