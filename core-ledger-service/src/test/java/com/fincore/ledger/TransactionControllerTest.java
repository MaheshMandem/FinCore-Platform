package com.fincore.ledger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TransactionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void fullHttpWorkflowAndMissingIdempotencyHeaderCheck() throws Exception {
        MvcResult createResult = mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ownerName": "HTTP Tester", "currency": "INR"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency", is("INR")))
                .andReturn();

        String accountId = com.jayway.jsonpath.JsonPath.read(createResult.getResponse().getContentAsString(), "$.id");

        // Missing Idempotency-Key header returns 400
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": "%s", "amount": 250.00}
                                """.formatted(accountId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode", is("MISSING_HEADER")));

        // Valid deposit succeeds
        mockMvc.perform(post("/api/v1/transactions/deposit")
                        .header("Idempotency-Key", "http-dep-" + accountId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": "%s", "amount": 250.00, "description": "API deposit"}
                                """.formatted(accountId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("POSTED")))
                .andExpect(jsonPath("$.idempotentReplay", is(false)));

        // Overdraft returns 422
        mockMvc.perform(post("/api/v1/transactions/withdraw")
                        .header("Idempotency-Key", "http-wd-" + accountId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountId": "%s", "amount": 999.00}
                                """.formatted(accountId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode", is("INSUFFICIENT_FUNDS")));

        // Audit check confirms balanced ledger
        mockMvc.perform(get("/api/v1/ledger/audit-check"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.doubleEntryBalanced", is(true)))
                .andExpect(jsonPath("$.accountingEquationBalanced", is(true)));
    }
}
