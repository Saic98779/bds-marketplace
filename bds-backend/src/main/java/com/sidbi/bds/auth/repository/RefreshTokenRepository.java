package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.RefreshToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface RefreshTokenRepository extends MongoRepository<RefreshToken, String> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    void deleteByUserId(String userId);

    void deleteByExpiresAtBefore(java.time.LocalDateTime dateTime);
}
