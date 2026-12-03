package vn.musicbox.identity.repository;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import vn.musicbox.identity.entity.RefreshToken;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /** Row lock on refresh so two concurrent requests cannot rotate the same token. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Revoked by rotation (a replacement was issued right after), as opposed to logout. */
    @Query("""
            SELECT count(t) > 0 FROM RefreshToken t
            WHERE t.userId = :userId AND t.id > :id
              AND t.createdAt >= :revokedAt AND t.createdAt < :until
            """)
    boolean existsReplacement(@Param("userId") Long userId, @Param("id") Long id,
            @Param("revokedAt") OffsetDateTime revokedAt, @Param("until") OffsetDateTime until);

    @Modifying
    @Query("""
            UPDATE RefreshToken t SET t.revokedAt = :now
            WHERE t.userId = :userId AND t.revokedAt IS NULL
              AND (:keepId IS NULL OR t.id <> :keepId)
            """)
    int revokeAllForUser(@Param("userId") Long userId, @Param("keepId") Long keepId, @Param("now") OffsetDateTime now);
}
