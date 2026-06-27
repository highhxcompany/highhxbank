package com.enterprise.banking.repository;

import com.enterprise.banking.model.SecurityToken;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SecurityTokenRepository extends JpaRepository<SecurityToken, UUID> {

    Optional<SecurityToken> findByTokenHashAndTokenType(String tokenHash, SecurityToken.TokenType tokenType);

    @Query("SELECT t FROM SecurityToken t WHERE t.userId = :userId AND t.tokenType = :type AND t.revokedAt IS NULL AND t.expiresAt > :now")
    Optional<SecurityToken> findValidToken(@Param("userId") UUID userId,
                                           @Param("type") SecurityToken.TokenType type,
                                           @Param("now") Instant now);

    @Modifying
    @Query("UPDATE SecurityToken t SET t.revokedAt = :now, t.revokedReason = :reason WHERE t.userId = :userId AND t.tokenType = :type AND t.revokedAt IS NULL")
    int revokeAllUserTokens(@Param("userId") UUID userId, @Param("type") SecurityToken.TokenType type,
                            @Param("now") Instant now, @Param("reason") String reason);

    @Modifying
    @Query("DELETE FROM SecurityToken t WHERE t.expiresAt < :cutoff AND t.tokenType NOT IN ('API_KEY')")
    int deleteExpiredTokens(@Param("cutoff") Instant cutoff);

    boolean existsByTokenHashAndRevokedAtIsNull(String tokenHash);

    @Query("SELECT t FROM SecurityToken t WHERE t.familyId = :familyId AND t.tokenType = 'REFRESH' ORDER BY t.rotationCounter DESC")
    java.util.List<SecurityToken> findByFamilyId(@Param("familyId") String familyId);

    @Modifying
    @Query("UPDATE SecurityToken t SET t.revokedAt = :now, t.revokedReason = 'FAMILY_COMPROMISED' WHERE t.familyId = :familyId AND t.revokedAt IS NULL")
    int revokeTokenFamily(@Param("familyId") String familyId, @Param("now") Instant now);
}
