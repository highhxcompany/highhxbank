package com.enterprise.banking.repository;

import com.enterprise.banking.model.Account;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface AccountRepository extends JpaRepository<Account, UUID>, JpaSpecificationExecutor<Account> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.id = :id AND a.deleted = false")
    Optional<Account> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Account a WHERE a.accountNumber = :accountNumber AND a.deleted = false")
    Optional<Account> findByAccountNumberForUpdate(@Param("accountNumber") String accountNumber);

    Optional<Account> findByAccountNumberAndDeletedFalse(String accountNumber);

    Optional<Account> findByIbanAndDeletedFalse(String iban);

    List<Account> findByUserIdAndDeletedFalse(UUID userId);

    List<Account> findByUserIdAndStatusAndDeletedFalse(UUID userId, Account.AccountStatus status);

    @Query("SELECT a FROM Account a WHERE a.user.id = :userId AND a.accountType = :type AND a.deleted = false")
    List<Account> findByUserIdAndType(@Param("userId") UUID userId, @Param("type") Account.AccountType type);

    @Query("SELECT a FROM Account a WHERE a.status = 'ACTIVE' AND a.lastTransactionAt < :cutoff AND a.deleted = false")
    List<Account> findDormantAccounts(@Param("cutoff") Instant cutoff);

    @Query("SELECT a FROM Account a WHERE a.balance < a.minimumBalance AND a.status = 'ACTIVE' AND a.deleted = false")
    List<Account> findAccountsBelowMinimumBalance();

    @Modifying
    @Query("UPDATE Account a SET a.balance = :balance, a.availableBalance = :availableBalance, a.updatedAt = :now WHERE a.id = :id")
    int updateBalance(@Param("id") UUID id, @Param("balance") BigDecimal balance,
                      @Param("availableBalance") BigDecimal availableBalance, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE Account a SET a.holdAmount = a.holdAmount + :amount WHERE a.id = :id")
    int increaseHoldAmount(@Param("id") UUID id, @Param("amount") BigDecimal amount);

    @Modifying
    @Query("UPDATE Account a SET a.holdAmount = a.holdAmount - :amount WHERE a.id = :id AND a.holdAmount >= :amount")
    int decreaseHoldAmount(@Param("id") UUID id, @Param("amount") BigDecimal amount);

    @Query("SELECT COUNT(a) FROM Account a WHERE a.user.id = :userId AND a.deleted = false")
    long countByUserId(@Param("userId") UUID userId);

    @Query("SELECT SUM(a.balance) FROM Account a WHERE a.user.id = :userId AND a.status = 'ACTIVE' AND a.deleted = false")
    Optional<BigDecimal> sumBalanceByUserId(@Param("userId") UUID userId);

    Page<Account> findByStatusAndDeletedFalse(Account.AccountStatus status, Pageable pageable);

    @Query(value = "SELECT * FROM accounts WHERE interest_rate > 0 AND status = 'ACTIVE' AND is_deleted = false", nativeQuery = true)
    List<Account> findInterestBearingAccounts();
}
