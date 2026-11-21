package com.zodiakk.analyticservice.recommendation.controller;

import com.zodiakk.analyticservice.common.enums.AnalyticsJobType;
import com.zodiakk.analyticservice.job.dto.RecommendationJobParameters;
import com.zodiakk.analyticservice.job.dto.response.JobAcceptedResponseDto;
import com.zodiakk.analyticservice.job.entity.AnalyticsJob;
import com.zodiakk.analyticservice.job.service.AnalyticsJobService;
import com.zodiakk.analyticservice.recommendation.dto.request.UpdateRecommendationRequestDto;
import com.zodiakk.analyticservice.recommendation.dto.response.AiRecommendationResponseDto;
import com.zodiakk.analyticservice.recommendation.entity.AiRecommendation;
import com.zodiakk.analyticservice.recommendation.service.RecommendationService;
import com.zodiakk.analyticservice.security.util.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/analytics/assessments/{assessmentId}/recommendations")
@RequiredArgsConstructor
public class RecommendationController {

    private final RecommendationService recommendationService;

    private final AnalyticsJobService jobService;

    @GetMapping
    public List<AiRecommendationResponseDto> list(@PathVariable UUID assessmentId) {
        return recommendationService.list(assessmentId).stream().map(this::toDto).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobAcceptedResponseDto generate(
            @PathVariable UUID assessmentId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey
    ) {
        recommendationService.assertCanGenerate(assessmentId);
        AnalyticsJob job = jobService.create(
                AnalyticsJobType.GENERATE_RECOMMENDATIONS,
                SecurityUtils.getCurrentUserId(),
                idempotencyKey,
                new RecommendationJobParameters(assessmentId)
        );
        return JobAcceptedResponseDto.builder()
                .jobId(job.getId())
                .status(job.getStatus())
                .statusUrl("/api/v1/analytics/jobs/" + job.getId())
                .build();
    }

    @PatchMapping("/{recommendationId}")
    @PreAuthorize("@analyticsAccess.isManager() or @analyticsAccess.isHrOrAdmin()")
    public AiRecommendationResponseDto update(
            @PathVariable UUID assessmentId,
            @PathVariable UUID recommendationId,
            @Valid @RequestBody UpdateRecommendationRequestDto request
    ) {
        return toDto(recommendationService.updateContent(assessmentId, recommendationId, request.getContent()));
    }

    private AiRecommendationResponseDto toDto(AiRecommendation recommendation) {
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
}
