package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.CatalogEnums;
import com.sidbi.bds.catalog.domain.ServiceListing;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface ServiceListingRepository extends MongoRepository<ServiceListing, String> {

    Optional<ServiceListing> findByIdAndSellerId(String id, String sellerId);

    long countBySellerId(String sellerId);

    long countByStatus(CatalogEnums.ListingStatus status);
    // Complex queries and updates are implemented via MongoTemplate in ListingService
}
