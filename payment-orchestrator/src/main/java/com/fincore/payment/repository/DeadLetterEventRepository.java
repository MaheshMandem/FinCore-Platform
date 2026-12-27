package com.fincore.payment.repository;

import com.fincore.payment.domain.DeadLetterEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DeadLetterEventRepository extends JpaRepository<DeadLetterEvent, String> {

    List<DeadLetterEvent> findByReplayedFalseOrderByCreatedAtAsc();
}
