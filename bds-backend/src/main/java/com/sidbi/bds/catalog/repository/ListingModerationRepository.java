package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.ListingModeration;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ListingModerationRepository extends MongoRepository<ListingModeration, String> {

    List<ListingModeration> findByListingIdOrderByCreatedAtDesc(String listingId);
}
