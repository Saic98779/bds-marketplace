package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.VerificationRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface VerificationRecordRepository extends MongoRepository<VerificationRecord, String> {

    List<VerificationRecord> findByUserIdOrderByCreatedAtDesc(String userId);
}
