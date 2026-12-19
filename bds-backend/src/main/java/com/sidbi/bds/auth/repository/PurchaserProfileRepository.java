package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.PurchaserProfile;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PurchaserProfileRepository extends MongoRepository<PurchaserProfile, String> {

    Optional<PurchaserProfile> findByUserId(String userId);

    List<PurchaserProfile> findByUserIdIn(Collection<String> userIds);
}
