package com.fincore.gateway.api;

import com.fincore.gateway.security.JwtAndRateLimitFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;

/**
 * Proxies authenticated & rate-limited requests to downstream microservices,
 * propagating X-Actor-Id, X-Actor-Role, X-Trace-Id, and Idempotency-Key.
 */
@RestController
@Tag(name = "Secured Proxy Routes", description = "Authenticated gateway entry points to Core Ledger (:8080) and Payment Orchestrator (:8081)")
@SecurityRequirement(name = "bearerAuth")
public class GatewayProxyController {

    private final RestClient coreLedgerClient;
    private final RestClient paymentClient;
    private final RestClient riskReconClient;

    public GatewayProxyController(
            RestClient.Builder builder,
            @Value("${fincore.routes.core-ledger-url:http://localhost:8080}") String coreLedgerUrl,
            @Value("${fincore.routes.payment-orchestrator-url:http://localhost:8081}") String paymentUrl,
            @Value("${fincore.routes.risk-recon-url:http://localhost:8083}") String riskReconUrl) {
        this.coreLedgerClient = builder.baseUrl(coreLedgerUrl).build();
        this.paymentClient = builder.baseUrl(paymentUrl).build();
        this.riskReconClient = builder.baseUrl(riskReconUrl).build();
    }

    @RequestMapping({
            "/api/v1/accounts/**",
            "/api/v1/transactions/**",
            "/api/v1/ledger/**",
            "/api/v1/customers/**",
            "/api/v1/loans/**",
            "/api/v1/audit/**",
            "/api/v1/payments/**",
            "/api/v1/risk/**",
            "/api/v1/recon/**"
    })
    @Operation(summary = "Forward authenticated API call to the target microservice")
    public ResponseEntity<String> proxy(HttpServletRequest request,
                                        @RequestBody(required = false) String body) {
        String uri = request.getRequestURI();
        if (request.getQueryString() != null && !request.getQueryString().isBlank()) {
            uri += "?" + request.getQueryString();
        }

        RestClient targetClient;
        if (uri.startsWith("/api/v1/payments")) {
            targetClient = paymentClient;
        } else if (uri.startsWith("/api/v1/risk") || uri.startsWith("/api/v1/recon")) {
            targetClient = riskReconClient;
        } else {
            targetClient = coreLedgerClient;
        }
        HttpMethod method = HttpMethod.valueOf(request.getMethod());

        var spec = targetClient.method(method).uri(uri);

        String idempotencyKey = request.getHeader("Idempotency-Key");
        if (idempotencyKey != null) {
            spec.header("Idempotency-Key", idempotencyKey);
        }
        Object actorId = request.getAttribute(JwtAndRateLimitFilter.ATTR_USER_ID);
        Object actorRole = request.getAttribute(JwtAndRateLimitFilter.ATTR_USER_ROLE);
        Object traceId = request.getAttribute(JwtAndRateLimitFilter.ATTR_TRACE_ID);
        if (actorId != null) spec.header("X-Actor-Id", actorId.toString());
        if (actorRole != null) spec.header("X-Actor-Role", actorRole.toString());
        if (traceId != null) spec.header("X-Trace-Id", traceId.toString());

        if (body != null) {
            spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }

        try {
            ResponseEntity<String> downstream = spec.retrieve().toEntity(String.class);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            return new ResponseEntity<>(downstream.getBody(), headers, downstream.getStatusCode());
        } catch (HttpStatusCodeException ex) {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            return new ResponseEntity<>(ex.getResponseBodyAsString(), headers, ex.getStatusCode());
        }
    }
}
