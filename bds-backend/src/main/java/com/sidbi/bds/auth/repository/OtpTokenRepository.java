package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.Enums;
import com.sidbi.bds.auth.domain.OtpToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface OtpTokenRepository extends MongoRepository<OtpToken, String> {

    Optional<OtpToken> findFirstByTargetHashAndPurposeAndConsumedFalseOrderByCreatedAtDesc(String targetHash, Enums.OtpPurpose purpose);

    Optional<OtpToken> findByChallengeHashAndConsumedFalse(String challengeHash);

    void deleteByTargetHashAndPurposeAndConsumedFalse(String targetHash, Enums.OtpPurpose purpose);

    void deleteByExpiresAtBefore(java.time.LocalDateTime dateTime);
}
