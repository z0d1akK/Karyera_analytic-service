package com.zodiakk.analyticservice.integration.client;

import com.zodiakk.analyticservice.integration.dto.CareerExplanationRequest;
import com.zodiakk.analyticservice.integration.dto.CareerExplanationResponse;
import com.zodiakk.analyticservice.integration.dto.CareerPathInterpretationRequest;
import com.zodiakk.analyticservice.integration.dto.CareerPathInterpretationResponse;
import com.zodiakk.analyticservice.integration.dto.DevelopmentRecommendationRequest;
import com.zodiakk.analyticservice.integration.dto.DevelopmentRecommendationResponse;
import com.zodiakk.analyticservice.integration.dto.TalentScreeningExplanationRequest;
import com.zodiakk.analyticservice.integration.dto.TalentScreeningExplanationResponse;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RateLimitedIntelligence {

    private final IntelligenceClient intelligenceClient;

    @RateLimiter(name = "intelligent-service")
    public CareerExplanationResponse explain(CareerExplanationRequest request) {
        return intelligenceClient.explain(request);
    }

    @RateLimiter(name = "intelligent-service")
    public DevelopmentRecommendationResponse recommend(DevelopmentRecommendationRequest request) {
        return intelligenceClient.recommend(request);
    }

    @RateLimiter(name = "intelligent-service")
    public CareerPathInterpretationResponse interpret(CareerPathInterpretationRequest request) {
        return intelligenceClient.interpret(request);
    }

    @RateLimiter(name = "intelligent-service")
    public TalentScreeningExplanationResponse explainScreening(TalentScreeningExplanationRequest request) {
        return intelligenceClient.explainScreening(request);
    }
}
