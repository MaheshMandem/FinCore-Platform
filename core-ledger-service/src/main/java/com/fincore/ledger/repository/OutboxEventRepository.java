package com.fincore.ledger.repository;

import com.fincore.ledger.domain.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, String> {

    List<OutboxEvent> findByAggregateId(String aggregateId);

    List<OutboxEvent> findTop50ByStatusOrderByCreatedAtAsc(String status);
}
