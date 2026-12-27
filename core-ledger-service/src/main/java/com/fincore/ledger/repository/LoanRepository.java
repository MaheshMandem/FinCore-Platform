package com.fincore.ledger.repository;

import com.fincore.ledger.domain.Loan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LoanRepository extends JpaRepository<Loan, String> {

    List<Loan> findByCustomerIdOrderByCreatedAtDesc(String customerId);

    List<Loan> findAllByOrderByCreatedAtDesc();
}
