package com.zodiakk.analyticservice.recommendation.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateRecommendationRequestDto {

    @NotBlank
    private String content;
}
