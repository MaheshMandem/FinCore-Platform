package com.fincore.ledger.repository;

import com.fincore.ledger.domain.Account;
import com.fincore.ledger.domain.AccountType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, String> {

    /**
     * Acquires a database row-level write lock (SELECT ... FOR UPDATE).
     * Combined with deterministic ID ordering, this eliminates race conditions and deadlocks.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountType = :type AND a.currency = :currency")
    Optional<Account> findVaultForUpdate(@Param("type") AccountType type, @Param("currency") String currency);

    @Query("SELECT COALESCE(SUM(a.balance), 0) FROM Account a WHERE a.accountType = :type")
    BigDecimal sumBalanceByType(@Param("type") AccountType type);
}
