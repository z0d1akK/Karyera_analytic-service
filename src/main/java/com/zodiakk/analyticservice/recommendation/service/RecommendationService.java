package com.zodiakk.analyticservice.recommendation.service;

import java.util.function.Supplier;

import com.zodiakk.analyticservice.assessment.entity.AssessmentSkillGap;
import com.zodiakk.analyticservice.assessment.entity.CareerAssessment;
import com.zodiakk.analyticservice.assessment.repository.AssessmentSkillGapRepository;
import com.zodiakk.analyticservice.assessment.repository.CareerAssessmentRepository;
import com.zodiakk.analyticservice.common.constants.KafkaEventConstants;
import com.zodiakk.analyticservice.common.enums.RecommendationStatus;
import com.zodiakk.analyticservice.common.exception.AssessmentNotFoundException;
import com.zodiakk.analyticservice.common.exception.ErrorMessages;
import com.zodiakk.analyticservice.integration.client.EmployeeClient;
import com.zodiakk.analyticservice.integration.client.RateLimitedIntelligence;
import com.zodiakk.analyticservice.integration.dto.CareerExplanationRequest;
import com.zodiakk.analyticservice.integration.dto.CareerExplanationResponse;
import com.zodiakk.analyticservice.integration.dto.DevelopmentRecommendationRequest;
import com.zodiakk.analyticservice.integration.dto.DevelopmentRecommendationResponse;
import com.zodiakk.analyticservice.integration.dto.IdsDto;
import com.zodiakk.analyticservice.integration.dto.ReferenceLookupDto;
import com.zodiakk.analyticservice.integration.dto.StoredRecommendation;
import com.zodiakk.analyticservice.integration.dto.CareerPathInterpretationRequest;
import com.zodiakk.analyticservice.integration.dto.CareerPathInterpretationResponse;
import com.zodiakk.analyticservice.recommendation.entity.AiRecommendation;
import com.zodiakk.analyticservice.recommendation.repository.AiRecommendationRepository;
import com.zodiakk.analyticservice.security.access.AnalyticsAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecommendationService {

    private static final int MAX_DEVELOPMENT_AREAS = 5;

    private final CareerAssessmentRepository assessmentRepository;

    private final AssessmentSkillGapRepository skillGapRepository;

    private final AiRecommendationRepository recommendationRepository;

    private final RateLimitedIntelligence intelligenceClient;

    private final EmployeeClient employeeClient;

    private final AnalyticsAccessService accessService;

    private final RecommendationFallback recommendationFallback;

    private final ObjectMapper objectMapper;

    public void assertCanGenerate(UUID assessmentId) {
        CareerAssessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
        accessService.requireSelfOrManager(assessment.getEmployeeId());
    }

    public AiRecommendation generate(UUID assessmentId) {
        CareerAssessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
        accessService.requireSelfOrManager(assessment.getEmployeeId());
        return generateUnchecked(assessment);
    }

    @Transactional
    public AiRecommendation updateContent(UUID assessmentId, UUID recommendationId, String content) {
        CareerAssessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
        accessService.requireManagerOrHr();
        accessService.requireSelfOrManager(assessment.getEmployeeId());
        AiRecommendation recommendation = recommendationRepository.findById(recommendationId)
                .orElseThrow(() -> new AssessmentNotFoundException(recommendationId));
        if (!assessmentId.equals(recommendation.getAssessmentId())) {
            throw new AssessmentNotFoundException(recommendationId);
        }
        recommendation.setContent(requireSummaryJson(content));
        return recommendation;
    }

    public AiRecommendation generateUnchecked(UUID assessmentId) {
        CareerAssessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
        return generateUnchecked(assessment);
    }

    private AiRecommendation generateUnchecked(CareerAssessment assessment) {
        failStaleRunning(assessment.getId());
        AiRecommendation recommendation = recommendationRepository.save(AiRecommendation.builder()
                .assessmentId(assessment.getId())
                .status(RecommendationStatus.RUNNING)
                .build());

        try {
            RecommendationInputs inputs = prepareInputs(assessment);
            CareerExplanationRequest explanationRequest = inputs.explanationRequest();
            DevelopmentRecommendationRequest developmentRequest = inputs.developmentRequest();

            CompletableFuture<CareerExplanationResponse> explanationFuture = CompletableFuture.supplyAsync(() -> {
                try {
                    return intelligenceClient.explain(explanationRequest);
                } catch (RuntimeException ex) {
                    log.warn("Intelligence explanation failed for assessment {}", assessment.getId(), ex);
                    return null;
                }
            });
            CompletableFuture<DevelopmentRecommendationResponse> developmentFuture = developmentRequest == null
                    ? CompletableFuture.completedFuture(null)
                    : CompletableFuture.supplyAsync(() -> {
                        try {
                            return intelligenceClient.recommend(developmentRequest);
                        } catch (RuntimeException ex) {
                            log.warn("Intelligence recommendations failed for assessment {}", assessment.getId(), ex);
                            return null;
                        }
                    });
            CompletableFuture.allOf(explanationFuture, developmentFuture).join();

            boolean usedFallback = false;
            CareerExplanationResponse explanation = explanationFuture.join();
            if (explanation == null || explanation.summary() == null || explanation.summary().isBlank()) {
                explanation = recommendationFallback.explain(explanationRequest);
                usedFallback = true;
            }

            DevelopmentRecommendationResponse development = developmentFuture.join();
            if (developmentRequest != null && !hasRecommendationText(development)) {
                development = recommendationFallback.recommend(developmentRequest);
                usedFallback = true;
            }

            RecommendationStatus status = usedFallback
                    || "FALLBACK".equalsIgnoreCase(explanation.status())
                    || (explanation.modelIdentifier() != null && explanation.modelIdentifier().contains("fallback"))
                    ? RecommendationStatus.FALLBACK
                    : RecommendationStatus.COMPLETED;
            recommendation.setStatus(status);
            recommendation.setModelIdentifier(explanation.modelIdentifier());
            recommendation.setPromptVersion(explanation.promptVersion() == null ? null : explanation.promptVersion().toString());
            recommendation.setGeneratedAt(OffsetDateTime.now(ZoneOffset.UTC));
            try {
                recommendation.setContent(objectMapper.writeValueAsString(new StoredRecommendation(explanation, development)));
            } catch (Exception ex) {
                recommendation.setStatus(RecommendationStatus.FAILED);
                recommendation.setErrorCode(KafkaEventConstants.ERROR_INVALID_EXPLANATION);
            }
            return recommendationRepository.save(recommendation);
        } catch (RuntimeException ex) {
            markFailed(recommendation);
            throw ex;
        } finally {
            if (recommendation.getStatus() == RecommendationStatus.RUNNING) {
                markFailed(recommendation);
            }
        }
    }

    private void failStaleRunning(UUID assessmentId) {
        List<AiRecommendation> existing = recommendationRepository.findAllByAssessmentIdOrderByCreatedAtDesc(assessmentId);
        if (existing == null) {
            return;
        }
        existing.stream()
                .filter(item -> item.getStatus() == RecommendationStatus.RUNNING)
                .forEach(this::markFailed);
    }

    private void markFailed(AiRecommendation recommendation) {
        recommendation.setStatus(RecommendationStatus.FAILED);
        recommendation.setGeneratedAt(OffsetDateTime.now(ZoneOffset.UTC));
        recommendationRepository.save(recommendation);
    }

    private String requireSummaryJson(String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException(ErrorMessages.INVALID_RECOMMENDATION_CONTENT);
        }
        try {
            var node = objectMapper.readTree(content);
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException(ErrorMessages.INVALID_RECOMMENDATION_CONTENT);
            }
            var summary = node.get("summary");
            if (summary == null || !summary.isString()) {
                var nested = node.path("explanation").get("summary");
                if (nested == null || !nested.isString()) {
                    throw new IllegalArgumentException(ErrorMessages.INVALID_RECOMMENDATION_CONTENT);
                }
                summary = nested;
            }
            String text = summary.asString(null);
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException(ErrorMessages.INVALID_RECOMMENDATION_CONTENT);
            }
            return content;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException(ErrorMessages.INVALID_RECOMMENDATION_CONTENT);
        }
    }

    @Transactional(readOnly = true)
    public List<AiRecommendation> list(UUID assessmentId) {
        CareerAssessment assessment = assessmentRepository.findById(assessmentId)
                .orElseThrow(() -> new AssessmentNotFoundException(assessmentId));
        accessService.requireSelfOrManager(assessment.getEmployeeId());
        return recommendationRepository.findAllByAssessmentIdOrderByCreatedAtDesc(assessmentId);
    }

    public String interpretCareerOptions(
            UUID employeeId,
            String currentPositionName,
            String currentGradeName,
            List<CareerAssessment> assessments
    ) {
        if (assessments == null || assessments.isEmpty()) {
            return null;
        }

        List<UUID> skillIds = assessments.stream()
                .flatMap(assessment -> skillGapRepository.findAllByAssessmentId(assessment.getId()).stream())
                .map(AssessmentSkillGap::getSkillId)
                .distinct()
                .toList();
        Map<UUID, String> skillNames = skillNames(skillIds);
        Map<UUID, String> positionNames = catalogNames(safeLookup(() -> employeeClient.positions(new IdsDto(
                assessments.stream().map(CareerAssessment::getTargetPositionId).distinct().toList()
        ))));
        Map<UUID, String> gradeNames = catalogNames(safeLookup(() -> employeeClient.grades(new IdsDto(
                assessments.stream().map(CareerAssessment::getTargetGradeId).distinct().toList()
        ))));

        CareerPathInterpretationResponse response = intelligenceClient.interpret(new CareerPathInterpretationRequest(
                UUID.randomUUID(),
                employeeId,
                "ru",
                currentPositionName,
                currentGradeName,
                assessments.stream().map(assessment -> {
                    List<AssessmentSkillGap> gaps = skillGapRepository.findAllByAssessmentId(assessment.getId());
                    return new CareerPathInterpretationRequest.Direction(
                            assessment.getTargetPositionId(),
                            positionNames.getOrDefault(assessment.getTargetPositionId(), "Цель"),
                            gradeNames.get(assessment.getTargetGradeId()),
                            assessment.getTotalScore(),
                            assessment.getMandatoryRequirementsMet(),
                            gaps.stream().filter(gap -> Boolean.TRUE.equals(gap.getRequirementMet()))
                                    .map(gap -> strength(gap, skillNames)).toList(),
                            gaps.stream().filter(gap -> !Boolean.TRUE.equals(gap.getRequirementMet()))
                                    .map(gap -> gap(gap, skillNames)).toList()
                    );
                }).toList()
        ));
        return response == null ? null : response.summary();
    }

    private boolean hasRecommendationText(DevelopmentRecommendationResponse development) {
        if (development == null || development.recommendations() == null) {
            return false;
        }
        return development.recommendations().stream().anyMatch(item ->
                (item.title() != null && !item.title().isBlank())
                        || (item.description() != null && !item.description().isBlank()));
    }

    private CareerExplanationRequest.SkillStrength strength(AssessmentSkillGap gap, Map<UUID, String> skillNames) {
        return new CareerExplanationRequest.SkillStrength(
                gap.getSkillId(),
                skillNames.getOrDefault(gap.getSkillId(), gap.getSkillId().toString()),
                gap.getActualLevel(),
                gap.getRequiredLevel()
        );
    }

    private CareerExplanationRequest.SkillGap gap(AssessmentSkillGap gap, Map<UUID, String> skillNames) {
        return new CareerExplanationRequest.SkillGap(
                gap.getSkillId(),
                skillNames.getOrDefault(gap.getSkillId(), gap.getSkillId().toString()),
                gap.getActualLevel(),
                gap.getRequiredLevel(),
                gap.getPriorityScore(),
                gap.getMandatory()
        );
    }

    private Map<UUID, String> catalogNames(ReferenceLookupDto lookup) {
        if (lookup == null || lookup.items() == null) {
            return Map.of();
        }
        return lookup.items().stream()
                .filter(item -> item.id() != null && item.name() != null)
                .collect(Collectors.toMap(ReferenceLookupDto.Item::id, ReferenceLookupDto.Item::name, (left, right) -> left));
    }

    private RecommendationInputs prepareInputs(CareerAssessment assessment) {
        List<AssessmentSkillGap> gaps = skillGapRepository.findAllByAssessmentId(assessment.getId());
        List<UUID> skillIds = gaps.stream().map(AssessmentSkillGap::getSkillId).distinct().toList();

        CompletableFuture<ReferenceLookupDto> positionsFuture = CompletableFuture.supplyAsync(() ->
                safeLookup(() -> employeeClient.positions(new IdsDto(List.of(assessment.getTargetPositionId())))));
        CompletableFuture<ReferenceLookupDto> gradesFuture = CompletableFuture.supplyAsync(() ->
                safeLookup(() -> employeeClient.grades(new IdsDto(List.of(assessment.getTargetGradeId())))));
        CompletableFuture<ReferenceLookupDto> skillsFuture = CompletableFuture.supplyAsync(() ->
                safeLookup(() -> employeeClient.skills(new IdsDto(skillIds))));
        CompletableFuture.allOf(positionsFuture, gradesFuture, skillsFuture).join();

        String positionName = name(positionsFuture.join());
        String gradeName = name(gradesFuture.join());
        Map<UUID, String> skillNames = catalogNames(skillsFuture.join());

        CareerExplanationRequest explanationRequest = new CareerExplanationRequest(
                UUID.randomUUID(),
                assessment.getId(),
                "ru",
                new CareerExplanationRequest.Target(positionName, gradeName),
                new CareerExplanationRequest.Scores(
                        assessment.getSkillScore(),
                        assessment.getExperienceScore() == null ? BigDecimal.ZERO : assessment.getExperienceScore(),
                        assessment.getTotalScore()
                ),
                assessment.getMandatoryRequirementsMet(),
                assessment.getDataQualityStatus().name(),
                gaps.stream()
                        .filter(gap -> Boolean.TRUE.equals(gap.getRequirementMet()))
                        .map(gap -> strength(gap, skillNames))
                        .toList(),
                gaps.stream()
                        .filter(gap -> !Boolean.TRUE.equals(gap.getRequirementMet()))
                        .map(gap -> gap(gap, skillNames))
                        .toList()
        );

        List<AssessmentSkillGap> developmentGaps = gaps.stream()
                .filter(gap -> !Boolean.TRUE.equals(gap.getRequirementMet()))
                .sorted(Comparator
                        .comparing(AssessmentSkillGap::getPriorityScore, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(AssessmentSkillGap::getSkillId))
                .limit(MAX_DEVELOPMENT_AREAS)
                .toList();
        DevelopmentRecommendationRequest developmentRequest = developmentGaps.isEmpty() ? null : new DevelopmentRecommendationRequest(
                UUID.randomUUID(),
                assessment.getId(),
                "ru",
                positionName,
                developmentGaps.stream()
                        .map(gap -> new DevelopmentRecommendationRequest.Area(
                                gap.getSkillId(),
                                skillNames.getOrDefault(gap.getSkillId(), gap.getSkillId().toString()),
                                gap.getActualLevel(),
                                gap.getRequiredLevel(),
                                gap.getPriorityScore()
                        ))
                        .toList(),
                new DevelopmentRecommendationRequest.Preferences(MAX_DEVELOPMENT_AREAS, true, true)
        );
        return new RecommendationInputs(explanationRequest, developmentRequest);
    }

    private record RecommendationInputs(
            CareerExplanationRequest explanationRequest,
            DevelopmentRecommendationRequest developmentRequest
    ) {
    }

    private Map<UUID, String> skillNames(List<UUID> skillIds) {
        return catalogNames(safeLookup(() -> employeeClient.skills(new IdsDto(skillIds))));
    }

    private ReferenceLookupDto safeLookup(Supplier<ReferenceLookupDto> call) {
        try {
            return call.get();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String name(ReferenceLookupDto lookup) {
        if (lookup == null || lookup.items() == null || lookup.items().isEmpty() || lookup.items().getFirst().name() == null) {
            return "Цель";
        }

        return lookup.items().getFirst().name();
    }
}
