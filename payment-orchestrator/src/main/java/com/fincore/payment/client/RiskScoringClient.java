package com.fincore.payment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

@Component
public class RiskScoringClient {

    private static final Logger log = LoggerFactory.getLogger(RiskScoringClient.class);

    private final RestClient restClient;
    private final boolean enabled;
    private final boolean failOpen;

    public RiskScoringClient(RestClient.Builder builder,
                             @Value("${fincore.risk.base-url:http://localhost:8083}") String baseUrl,
                             @Value("${fincore.risk.enabled:true}") boolean enabled,
                             @Value("${fincore.risk.fail-open:true}") boolean failOpen) {
        this.restClient = builder.baseUrl(baseUrl).build();
        this.enabled = enabled;
        this.failOpen = failOpen;
    }

    public record RiskScorePayload(
            @JsonProperty("account_id") String accountId,
            @JsonProperty("beneficiary_iban") String beneficiaryIban,
            BigDecimal amount,
            String currency
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RiskDecision(
            String decision,
            @JsonProperty("risk_score") double riskScore,
            List<String> reasons,
            @JsonProperty("review_id") String reviewId
    ) {}

    public RiskDecision evaluate(String accountId, String beneficiaryIban, BigDecimal amount, String currency) {
        if (!enabled) {
            return new RiskDecision("APPROVE", 0.0, List.of("Risk engine disabled"), null);
        }
        try {
            RiskDecision res = restClient.post()
                    .uri("/api/v1/risk/score")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new RiskScorePayload(accountId, beneficiaryIban, amount, currency))
                    .retrieve()
                    .body(RiskDecision.class);
            return res != null ? res : new RiskDecision("APPROVE", 0.0, List.of("Empty response"), null);
        } catch (Exception ex) {
            if (failOpen) {
                log.warn("Risk service unreachable ({}); failing open in dev mode", ex.getMessage());
                return new RiskDecision("APPROVE", 0.0, List.of("Risk service unavailable (fail-open)"), null);
            }
            throw ex;
        }
    }
}
