package com.zodiakk.analyticservice.assessment.service;

import com.zodiakk.analyticservice.assessment.dto.response.AssessmentComponentResponseDto;
import com.zodiakk.analyticservice.assessment.dto.response.AssessmentSkillGapResponseDto;
import com.zodiakk.analyticservice.assessment.dto.response.CareerAssessmentResponseDto;
import com.zodiakk.analyticservice.assessment.entity.AssessmentComponent;
import com.zodiakk.analyticservice.assessment.entity.AssessmentSkillGap;
import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;
import com.zodiakk.analyticservice.assessment.repository.AssessmentComponentRepository;
import com.zodiakk.analyticservice.assessment.repository.AssessmentSkillGapRepository;
import com.zodiakk.analyticservice.assessment.repository.CareerAssessmentRepository;
import com.zodiakk.analyticservice.common.exception.AssessmentNotFoundException;
import com.zodiakk.analyticservice.recommendation.dto.response.AiRecommendationResponseDto;
import com.zodiakk.analyticservice.recommendation.entity.AiRecommendation;
import com.zodiakk.analyticservice.recommendation.repository.AiRecommendationRepository;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AssessmentQueryService {

    private final CareerAssessmentRepository assessmentRepository;

    private final AssessmentSkillGapRepository skillGapRepository;

    private final AssessmentComponentRepository componentRepository;

    private final AnalyticsAccessService accessService;

    private final AiRecommendationRepository recommendationRepository;

    public CareerAssessmentResponseDto get(UUID assessmentId) {
        CareerAssessment assessment = required(assessmentId);
        accessService.requireSelfOrManager(assessment.getEmployeeId());
        return toDto(assessment);
    }

    public CareerAssessmentResponseDto getInternal(UUID assessmentId) {
        return toDto(required(assessmentId));
    }

    public List<CareerAssessmentResponseDto> history(UUID employeeId) {
        accessService.requireSelfOrManager(employeeId);
        return assessmentRepository.findAllByEmployeeIdOrderByCalculatedAtDesc(employeeId).stream()
                .map(this::toHeaderDto)
                .toList();
    }

    public CareerAssessment assessmentOwnedBy(UUID assessmentId, UUID employeeId) {
        CareerAssessment assessment = required(assessmentId);
        if (!employeeId.equals(assessment.getEmployeeId())) {
            throw new AssessmentNotFoundException(assessmentId);
        }
        return assessment;
    }

    public Optional<CareerAssessment> latestForTarget(UUID employeeId, UUID targetPositionId, UUID targetGradeId) {
        return assessmentRepository.findFirstByEmployeeIdAndTargetPositionIdAndTargetGradeIdOrderByCalculatedAtDesc(
                employeeId,
                targetPositionId,
                targetGradeId
        );
    }

    public List<AssessmentSkillGapResponseDto> skillGaps(UUID assessmentId) {
        CareerAssessment assessment = required(assessmentId);
        accessService.requireSelfOrManager(assessment.getEmployeeId());
        return skillGapRepository.findAllByAssessmentId(assessmentId).stream().map(this::toGap).toList();
    }

    private CareerAssessment required(UUID assessmentId) {
        return assessmentRepository.findById(assessmentId).orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
    }

    private CareerAssessmentResponseDto toHeaderDto(CareerAssessment assessment) {
        return CareerAssessmentResponseDto.builder()
                .id(assessment.getId())
                .createdAt(assessment.getCreatedAt())
                .jobId(assessment.getJobId())
                .employeeId(assessment.getEmployeeId())
                .targetPositionId(assessment.getTargetPositionId())
                .targetGradeId(assessment.getTargetGradeId())
                .requirementId(assessment.getRequirementId())
                .requirementRevision(assessment.getRequirementRevision())
                .methodologyVersion(assessment.getMethodologyVersion())
                .skillScore(assessment.getSkillScore())
                .experienceScore(assessment.getExperienceScore())
                .totalScore(assessment.getTotalScore())
                .mandatoryRequirementsMet(assessment.getMandatoryRequirementsMet())
                .dataQualityStatus(assessment.getDataQualityStatus())
                .inputSnapshot(assessment.getInputSnapshot())
                .inputHash(assessment.getInputHash())
                .isStale(assessment.getIsStale())
                .calculatedAt(assessment.getCalculatedAt())
                .build();
    }

    private CareerAssessmentResponseDto toDto(CareerAssessment assessment) {
        List<AssessmentSkillGap> gaps = skillGapRepository.findAllByAssessmentId(assessment.getId());
        List<AssessmentComponent> components = componentRepository.findAllByAssessmentId(assessment.getId());

        CareerAssessmentResponseDto dto = toHeaderDto(assessment);
        dto.setSkillGaps(gaps.stream().map(this::toGap).toList());
        dto.setComponents(components.stream().map(component -> {
            var item = new AssessmentComponentResponseDto();
            item.setId(component.getId());
            item.setAssessmentId(component.getAssessmentId());
            item.setComponentCode(component.getComponentCode());
            item.setRawScore(component.getRawScore());
            item.setCoefficient(component.getCoefficient());
            item.setWeightedScore(component.getWeightedScore());
            item.setDetails(component.getDetails());
            return item;
        }).toList());
        dto.setRecommendations(recommendationRepository.findAllByAssessmentIdOrderByCreatedAtDesc(assessment.getId())
                .stream()
                .map(this::toRecommendation)
                .toList());
        return dto;
    }

    private AiRecommendationResponseDto toRecommendation(AiRecommendation recommendation) {
        return AiRecommendationResponseDto.builder()
                .id(recommendation.getId())
                .createdAt(recommendation.getCreatedAt())
                .assessmentId(recommendation.getAssessmentId())
                .status(recommendation.getStatus())
                .modelIdentifier(recommendation.getModelIdentifier())
                .promptVersion(recommendation.getPromptVersion())
                .content(recommendation.getContent())
                .errorCode(recommendation.getErrorCode())
                .generatedAt(recommendation.getGeneratedAt())
                .build();
    }

    private AssessmentSkillGapResponseDto toGap(AssessmentSkillGap gap) {
        return AssessmentSkillGapResponseDto.builder()
                .id(gap.getId())
                .assessmentId(gap.getAssessmentId())
                .skillId(gap.getSkillId())
                .actualLevel(gap.getActualLevel())
                .requiredLevel(gap.getRequiredLevel())
                .weight(gap.getWeight())
                .absoluteGap(gap.getAbsoluteGap())
                .normalizedGap(gap.getNormalizedGap())
                .priorityScore(gap.getPriorityScore())
                .mandatory(gap.getMandatory())
                .requirementMet(gap.getRequirementMet())
                .build();
    }
}
