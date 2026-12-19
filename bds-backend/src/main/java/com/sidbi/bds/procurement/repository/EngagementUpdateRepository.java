package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.EngagementUpdate;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface EngagementUpdateRepository extends MongoRepository<EngagementUpdate, String> {

    List<EngagementUpdate> findByEngagementIdOrderByCreatedAtDesc(String engagementId);
}
