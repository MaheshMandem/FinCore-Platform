package com.fincore.payment.repository;

import com.fincore.payment.domain.PaymentSaga;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PaymentSagaRepository extends JpaRepository<PaymentSaga, String> {

    Optional<PaymentSaga> findByIdempotencyKey(String idempotencyKey);

    List<PaymentSaga> findTop50ByOrderByCreatedAtDesc();
}
