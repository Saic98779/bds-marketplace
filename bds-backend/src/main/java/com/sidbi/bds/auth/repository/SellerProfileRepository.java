package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.SellerProfile;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SellerProfileRepository extends MongoRepository<SellerProfile, String> {

    Optional<SellerProfile> findByUserId(String userId);

    List<SellerProfile> findByUserIdIn(Collection<String> userIds);

    boolean existsByPanHash(String panHash);
}
