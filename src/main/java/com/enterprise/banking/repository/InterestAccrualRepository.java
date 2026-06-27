package com.enterprise.banking.repository;

import com.enterprise.banking.model.InterestAccrual;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InterestAccrualRepository extends JpaRepository<InterestAccrual, UUID> {

    List<InterestAccrual> findByAccountIdAndStatus(UUID accountId, InterestAccrual.AccrualStatus status);

    Optional<InterestAccrual> findByAccountIdAndAccrualDate(UUID accountId, LocalDate date);

    @Query("SELECT COALESCE(SUM(i.dailyAccrual), 0) FROM InterestAccrual i WHERE i.account.id = :accountId AND i.period = :period AND i.status = 'ACCRUED'")
    Optional<BigDecimal> sumPendingAccrualForPeriod(@Param("accountId") UUID accountId, @Param("period") String period);

    @Query("SELECT i FROM InterestAccrual i WHERE i.status = 'ACCRUED' AND i.account.accountType IN ('SAVINGS', 'MONEY_MARKET', 'CERTIFICATE_OF_DEPOSIT')")
    List<InterestAccrual> findAllPendingPostings();

    @Modifying
    @Query("UPDATE InterestAccrual i SET i.status = 'POSTED', i.postedAt = CURRENT_TIMESTAMP, i.transactionId = :txnId WHERE i.id = :id")
    int markAsPosted(@Param("id") UUID id, @Param("txnId") UUID txnId);

    List<InterestAccrual> findByAccountIdAndAccrualDateBetween(UUID accountId, LocalDate from, LocalDate to);
}
