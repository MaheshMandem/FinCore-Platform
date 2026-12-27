package com.fincore.gateway;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "fincore.rate-limit.requests-per-minute=10"
})
@AutoConfigureMockMvc
class GatewaySecurityAndRateLimitTest {

    private static HttpServer stubBackend;

    @DynamicPropertySource
    static void registerStubBackend(DynamicPropertyRegistry registry) throws Exception {
        stubBackend = HttpServer.create(new InetSocketAddress(0), 0);
        stubBackend.createContext("/", exchange -> {
            String actor = exchange.getRequestHeaders().getFirst("X-Actor-Id");
            String role = exchange.getRequestHeaders().getFirst("X-Actor-Role");
            String trace = exchange.getRequestHeaders().getFirst("X-Trace-Id");
            byte[] resp = ("{\"proxied\":true,\"actor\":\"" + actor + "\",\"role\":\"" + role + "\",\"trace\":\"" + trace + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        stubBackend.start();
        String baseUrl = "http://localhost:" + stubBackend.getAddress().getPort();
        registry.add("fincore.routes.core-ledger-url", () -> baseUrl);
        registry.add("fincore.routes.payment-orchestrator-url", () -> baseUrl);
    }

    @AfterAll
    static void stopStub() {
        if (stubBackend != null) {
            stubBackend.stop(0);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void enforcesJwtAuthenticationRbacRolesAndRateLimit() throws Exception {
        // 1. Unauthenticated request returns 401
        mockMvc.perform(get("/api/v1/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("UNAUTHORIZED")))
                .andExpect(header().exists("X-Trace-Id"));

        // 2. CUSTOMER JWT: allowed on /accounts, blocked (403) on KYC decision, audit logs, and audit-check
        String customerToken = fetchToken("cust-rate-test", "CUSTOMER");

        mockMvc.perform(get("/api/v1/accounts")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proxied", is(true)))
                .andExpect(jsonPath("$.actor", is("cust-rate-test")))
                .andExpect(jsonPath("$.role", is("CUSTOMER")));

        mockMvc.perform(post("/api/v1/customers/c1/kyc/decision")
                        .header("Authorization", "Bearer " + customerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"VERIFIED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode", is("FORBIDDEN")));

        mockMvc.perform(get("/api/v1/audit/logs")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/accounts/chart")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden());

        // 2b. Real BCrypt Login (valid admin & invalid password)
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@fincore.bank\",\"password\":\"WrongPass\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode", is("INVALID_CREDENTIALS")));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@fincore.bank\",\"password\":\"Admin@123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("ADMIN")));

        // 3. COMPLIANCE_OFFICER JWT: allowed on /audit/logs, blocked (403) on ADMIN-only /ledger/audit-check
        String officerToken = fetchToken("officer-1", "COMPLIANCE_OFFICER");

        mockMvc.perform(get("/api/v1/audit/logs")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("COMPLIANCE_OFFICER")));

        mockMvc.perform(get("/api/v1/ledger/audit-check")
                        .header("Authorization", "Bearer " + officerToken))
                .andExpect(status().isForbidden());

        // 4. Rate Limit Proof (limit=10/min): burst 11 calls for one user -> 11th returns 429
        String burstToken = fetchToken("burst-user", "ADMIN");
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(get("/api/v1/ledger/audit-check")
                            .header("Authorization", "Bearer " + burstToken))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/v1/ledger/audit-check")
                        .header("Authorization", "Bearer " + burstToken))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode", is("RATE_LIMIT_EXCEEDED")));
    }

    private String fetchToken(String userId, String role) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }
}
