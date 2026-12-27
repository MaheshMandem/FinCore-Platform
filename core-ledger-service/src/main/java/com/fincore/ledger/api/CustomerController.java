package com.fincore.ledger.api;

import com.fincore.ledger.api.dto.KycLoanDtos.CustomerResponse;
import com.fincore.ledger.api.dto.KycLoanDtos.KycDecisionRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.RegisterCustomerRequest;
import com.fincore.ledger.service.CustomerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/customers")
@Tag(name = "Customers & KYC", description = "Customer onboarding with PII masking and KYC verification workflow")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a new customer (PAN is masked automatically)")
    public CustomerResponse register(
            @Valid @RequestBody RegisterCustomerRequest request,
            @RequestHeader(value = "X-Actor-Id", defaultValue = "self-service") String actorId,
            @RequestHeader(value = "X-Actor-Role", defaultValue = "CUSTOMER") String actorRole,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId) {
        return customerService.register(request, actorId, actorRole, traceId);
    }

    @GetMapping
    @Operation(summary = "List registered customers and their KYC status")
    public java.util.List<CustomerResponse> listCustomers() {
        return customerService.listCustomers();
    }

    @GetMapping("/{customerId}")
    @Operation(summary = "Get customer profile and KYC status")
    public CustomerResponse getCustomer(@PathVariable String customerId) {
        return customerService.getCustomer(customerId);
    }

    @PostMapping("/{customerId}/kyc/decision")
    @Operation(summary = "Compliance officer approves or rejects customer KYC")
    public CustomerResponse decideKyc(
            @PathVariable String customerId,
            @Valid @RequestBody KycDecisionRequest request,
            @RequestHeader(value = "X-Actor-Id", defaultValue = "compliance-officer") String actorId,
            @RequestHeader(value = "X-Actor-Role", defaultValue = "COMPLIANCE_OFFICER") String actorRole,
            @RequestHeader(value = "X-Trace-Id", required = false) String traceId) {
        return customerService.decideKyc(customerId, request, actorId, actorRole, traceId);
    }
}
