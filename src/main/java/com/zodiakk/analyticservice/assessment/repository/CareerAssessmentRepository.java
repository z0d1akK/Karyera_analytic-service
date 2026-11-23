package com.zodiakk.analyticservice.assessment.repository;

import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.*;

@Repository
public interface CareerAssessmentRepository extends JpaRepository<CareerAssessment, UUID> {

    List<CareerAssessment> findAllByEmployeeIdOrderByCalculatedAtDesc(UUID employeeId);

    List<CareerAssessment> findAllByJobId(UUID jobId);

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE CareerAssessment a
            SET a.isStale = true
            WHERE a.employeeId = :employeeId
              AND a.isStale = false
            """)
    int markStaleByEmployee(@Param("employeeId") UUID employeeId);

    @Modifying(clearAutomatically = true)
    @Query("""
            UPDATE CareerAssessment a
            SET a.isStale = true
            WHERE a.targetPositionId = :positionId
              AND a.targetGradeId = :gradeId
              AND a.isStale = false
            """)
    int markStaleByTarget(
            @Param("positionId") UUID positionId,
            @Param("gradeId") UUID gradeId
    );

    @Query(value = """
            SELECT a.*
            FROM career_assessments a
            WHERE a.is_stale = false
              AND NOT EXISTS (
                  SELECT 1 FROM analytics_jobs child_job
                  WHERE child_job.id = a.job_id
                    AND child_job.parameters @> CAST('{"child":true}' AS jsonb)
              )
              AND a.calculated_at = (
                  SELECT MAX(other.calculated_at)
                  FROM career_assessments other
                  WHERE other.employee_id = a.employee_id
                    AND other.is_stale = false
                    AND NOT EXISTS (
                        SELECT 1 FROM analytics_jobs other_child
                        WHERE other_child.id = other.job_id
                          AND other_child.parameters @> CAST('{"child":true}' AS jsonb)
                    )
              )
            """, nativeQuery = true)
    List<CareerAssessment> findLatestFresh();

    @Query(value = """
            SELECT a.*
            FROM career_assessments a
            WHERE a.is_stale = false
              AND a.employee_id IN (:employeeIds)
              AND NOT EXISTS (
                  SELECT 1 FROM analytics_jobs child_job
                  WHERE child_job.id = a.job_id
                    AND child_job.parameters @> CAST('{"child":true}' AS jsonb)
              )
              AND a.calculated_at = (
                  SELECT MAX(other.calculated_at)
                  FROM career_assessments other
                  WHERE other.employee_id = a.employee_id
                    AND other.is_stale = false
                    AND NOT EXISTS (
                        SELECT 1 FROM analytics_jobs other_child
                        WHERE other_child.id = other.job_id
                          AND other_child.parameters @> CAST('{"child":true}' AS jsonb)
                    )
              )
            """, nativeQuery = true)
    List<CareerAssessment> findLatestFreshByEmployeeIdIn(@Param("employeeIds") List<UUID> employeeIds);

    @Query("""
            SELECT a
            FROM CareerAssessment a
            WHERE a.employeeId = :employeeId
              AND a.calculatedAt >= :from
              AND a.calculatedAt < :to
            ORDER BY a.calculatedAt
            """)
    List<CareerAssessment> findHistory(
            @Param("employeeId") UUID employeeId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

    @Query("""
            SELECT a
            FROM CareerAssessment a
            WHERE a.isStale = false
              AND a.calculatedAt >= :from
              AND a.calculatedAt < :to
            """)
    List<CareerAssessment> findFreshInRange(
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

}
