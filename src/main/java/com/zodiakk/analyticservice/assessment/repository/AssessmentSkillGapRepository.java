package com.zodiakk.analyticservice.assessment.repository;

import com.zodiakk.analyticservice.assessment.entity.AssessmentSkillGap;

import org.springframework.data.jpa.repository.*;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public interface AssessmentSkillGapRepository extends JpaRepository<AssessmentSkillGap, UUID> {

    List<AssessmentSkillGap> findAllByAssessmentId(UUID assessmentId);

    long countByAssessmentIdAndRequirementMetFalse(UUID assessmentId);

    List<AssessmentSkillGap> findAllByAssessmentIdInAndRequirementMetFalse(Collection<UUID> assessmentIds);

}
