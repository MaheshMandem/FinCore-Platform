package com.fincore.payment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

@Component
public class LedgerRestClient {

    private final RestClient restClient;

    public LedgerRestClient(RestClient.Builder builder,
                            @Value("${fincore.ledger.base-url:http://localhost:8080}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public record LedgerActionPayload(String accountId, BigDecimal amount, String description) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record LedgerReceiptResponse(String journalEntryId, String status) {}

    public String reserve(String idempotencyKey, String accountId, BigDecimal amount, String description) {
        return call("/api/v1/transactions/reserve", idempotencyKey, accountId, amount, description);
    }

    public String settle(String idempotencyKey, String accountId, BigDecimal amount, String description) {
        return call("/api/v1/transactions/settle", idempotencyKey, accountId, amount, description);
    }

    public String compensate(String idempotencyKey, String accountId, BigDecimal amount, String description) {
        return call("/api/v1/transactions/compensate", idempotencyKey, accountId, amount, description);
    }

    private String call(String path, String idempotencyKey, String accountId, BigDecimal amount, String description) {
        LedgerReceiptResponse receipt = restClient.post()
                .uri(path)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new LedgerActionPayload(accountId, amount, description))
                .retrieve()
                .body(LedgerReceiptResponse.class);
        return receipt != null ? receipt.journalEntryId() : null;
    }
}
