package com.enterprise.banking.repository;

import com.enterprise.banking.model.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByUsernameAndDeletedFalse(String username);

    Optional<User> findByEmailAndDeletedFalse(String email);

    Optional<User> findByNationalIdAndDeletedFalse(String nationalId);

    boolean existsByEmailAndDeletedFalse(String email);

    boolean existsByUsernameAndDeletedFalse(String username);

    boolean existsByNationalIdAndDeletedFalse(String nationalId);

    @Modifying
    @Query("UPDATE User u SET u.failedLoginAttempts = u.failedLoginAttempts + 1 WHERE u.id = :id")
    int incrementFailedLoginAttempts(@Param("id") UUID id);

    @Modifying
    @Query("UPDATE User u SET u.failedLoginAttempts = 0, u.accountLockedUntil = null WHERE u.id = :id")
    int resetFailedLoginAttempts(@Param("id") UUID id);

    @Modifying
    @Query("UPDATE User u SET u.status = :status WHERE u.id = :id")
    int updateStatus(@Param("id") UUID id, @Param("status") User.UserStatus status);

    @Query("SELECT u FROM User u WHERE u.kycStatus = 'PENDING_REVIEW' AND u.deleted = false")
    Page<User> findPendingKycReview(Pageable pageable);

    @Query("SELECT u FROM User u WHERE u.riskScore > :threshold AND u.deleted = false")
    Page<User> findHighRiskUsers(@Param("threshold") Double threshold, Pageable pageable);
}
