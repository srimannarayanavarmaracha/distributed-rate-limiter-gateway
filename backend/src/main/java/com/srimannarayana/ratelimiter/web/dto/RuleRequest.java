package com.srimannarayana.ratelimiter.web.dto;

import com.srimannarayana.ratelimiter.domain.AlgorithmType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RuleRequest(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Size(max = 255)
    @Pattern(regexp = "^/api/[A-Za-z0-9_*/{}.-]+$", message = "pathPattern must be an API path pattern")
    String pathPattern,
    @NotBlank @Pattern(regexp = "(?i)GET|POST|PUT|PATCH|DELETE|\\*", message = "Unsupported HTTP method")
    String httpMethod,
    @Min(1) @Max(100000) int capacity,
    @DecimalMin("0.001") @DecimalMax("10000.0") double refillTokensPerSecond,
    @Min(1) @Max(86400) int windowSeconds,
    @NotNull AlgorithmType algorithm,
    boolean enabled
) {}
