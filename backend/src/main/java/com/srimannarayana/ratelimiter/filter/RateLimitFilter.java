package com.srimannarayana.ratelimiter.filter;

import com.srimannarayana.ratelimiter.domain.RateLimitRule;
import com.srimannarayana.ratelimiter.engine.RateLimitDecision;
import com.srimannarayana.ratelimiter.service.RateLimitEvaluationService;
import com.srimannarayana.ratelimiter.service.RateLimitRuleService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimitFilter extends OncePerRequestFilter {
    private static final int MAX_CLIENT_KEY_LENGTH = 128;
    private final RateLimitRuleService ruleService;
    private final RateLimitEvaluationService evaluationService;

    public RateLimitFilter(RateLimitRuleService ruleService, RateLimitEvaluationService evaluationService) {
        this.ruleService = ruleService;
        this.evaluationService = evaluationService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/demo/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        Optional<RateLimitRule> ruleOpt = ruleService.findMatchingRule(request.getRequestURI(), request.getMethod());
        if (ruleOpt.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        RateLimitRule rule = ruleOpt.get();
        RateLimitDecision decision = evaluationService.evaluate(resolveClientKey(request), rule);
        response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));
        response.setHeader("X-RateLimit-Reset", String.valueOf(decision.resetEpochSeconds()));
        response.setHeader("X-RateLimit-Algorithm", decision.algorithm().name());
        response.setHeader("X-RateLimit-Backend", decision.backend());

        if (!decision.allowed()) {
            response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write("""
                {"type":"about:blank","title":"Too Many Requests","status":429,"detail":"Rate limit exceeded. Retry after %d seconds."}
                """.formatted(decision.retryAfterSeconds()));
            return;
        }
        chain.doFilter(request, response);
    }

    private String resolveClientKey(HttpServletRequest request) {
        // X-Client-Id is a caller-controlled partition key for demonstrations, not an authenticated identity.
        String supplied = request.getHeader("X-Client-Id");
        if (supplied != null && !supplied.isBlank() && supplied.length() <= MAX_CLIENT_KEY_LENGTH) {
            return supplied.trim();
        }
        // Never trust X-Forwarded-For directly: only a configured, trusted proxy may establish client IP.
        return request.getRemoteAddr();
    }
}
