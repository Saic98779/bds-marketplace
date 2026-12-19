package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ReviewRepository extends MongoRepository<Review, String> {

    Optional<Review> findByEngagementId(String engagementId);

    Page<Review> findBySellerIdAndVisibleTrue(String sellerId, Pageable pageable);

    Page<Review> findBySellerId(String sellerId, Pageable pageable);
    // distribution() and aggregate() are via MongoTemplate in ReviewService
}
