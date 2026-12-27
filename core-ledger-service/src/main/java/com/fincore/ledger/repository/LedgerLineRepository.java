package com.fincore.ledger.repository;

import com.fincore.ledger.domain.EntryType;
import com.fincore.ledger.domain.LedgerLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface LedgerLineRepository extends JpaRepository<LedgerLine, String> {

    List<LedgerLine> findByAccountIdOrderByCreatedAtDesc(String accountId);

    List<LedgerLine> findByJournalEntryIdOrderByCreatedAtAsc(String journalEntryId);

    @Query("SELECT COALESCE(SUM(l.amount), 0) FROM LedgerLine l WHERE l.entryType = :entryType")
    BigDecimal sumAmountByEntryType(@Param("entryType") EntryType entryType);
}
