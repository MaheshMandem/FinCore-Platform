package com.fincore.ledger.service;

import com.fincore.ledger.api.dto.KycLoanDtos.CustomerResponse;
import com.fincore.ledger.api.dto.KycLoanDtos.KycDecisionRequest;
import com.fincore.ledger.api.dto.KycLoanDtos.RegisterCustomerRequest;
import com.fincore.ledger.domain.Customer;
import com.fincore.ledger.domain.KycStatus;
import com.fincore.ledger.domain.OutboxEvent;
import com.fincore.ledger.exception.LedgerException;
import com.fincore.ledger.repository.CustomerRepository;
import com.fincore.ledger.repository.OutboxEventRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final AuditService auditService;

    public CustomerService(CustomerRepository customerRepository,
                           OutboxEventRepository outboxEventRepository,
                           AuditService auditService) {
        this.customerRepository = customerRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.auditService = auditService;
    }

    @Transactional
    public CustomerResponse register(RegisterCustomerRequest request, String actorId, String actorRole, String traceId) {
        String normalizedEmail = request.email().trim().toLowerCase();
        if (customerRepository.findByEmail(normalizedEmail).isPresent()) {
            throw new LedgerException("EMAIL_ALREADY_REGISTERED",
                    "Customer already registered with email", HttpStatus.CONFLICT);
        }

        String maskedPan = PiiMasker.maskPan(request.panNumber());
        Customer customer = customerRepository.save(
                Customer.register(request.fullName().trim(), normalizedEmail, maskedPan));

        auditService.record(actorId, actorRole, "CUSTOMER_REGISTERED", "CUSTOMER", customer.getId(),
                "email=" + PiiMasker.maskEmail(normalizedEmail) + ", pan=" + maskedPan, traceId);

        return CustomerResponse.from(customer);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(String customerId) {
        return CustomerResponse.from(findCustomer(customerId));
    }

    @Transactional(readOnly = true)
    public java.util.List<CustomerResponse> listCustomers() {
        return customerRepository.findAll().stream()
                .map(CustomerResponse::from)
                .toList();
    }

    @Transactional
    public CustomerResponse decideKyc(String customerId, KycDecisionRequest request,
                                      String actorId, String actorRole, String traceId) {
        if (request.decision() == KycStatus.PENDING) {
            throw new LedgerException("INVALID_KYC_DECISION",
                    "KYC decision must be VERIFIED or REJECTED", HttpStatus.BAD_REQUEST);
        }
        Customer customer = findCustomer(customerId);
        String remarks = request.remarks() != null ? request.remarks() : "Reviewed by compliance";
        customer.applyKycDecision(request.decision(), remarks);
        customerRepository.save(customer);

        outboxEventRepository.save(OutboxEvent.pending(
                "CUSTOMER",
                customer.getId(),
                "KYC_" + request.decision().name(),
                "{\"customerId\":\"" + customer.getId() + "\",\"kycStatus\":\"" + request.decision().name() + "\"}"
        ));

        auditService.record(actorId, actorRole, "KYC_" + request.decision().name(), "CUSTOMER",
                customer.getId(), "remarks=" + remarks, traceId);

        return CustomerResponse.from(customer);
    }

    public Customer findCustomer(String customerId) {
        return customerRepository.findById(customerId)
                .orElseThrow(() -> new LedgerException("CUSTOMER_NOT_FOUND",
                        "Customer not found: " + customerId, HttpStatus.NOT_FOUND));
    }
}
