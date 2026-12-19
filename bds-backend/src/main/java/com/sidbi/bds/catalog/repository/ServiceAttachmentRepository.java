package com.sidbi.bds.catalog.repository;

import com.sidbi.bds.catalog.domain.ServiceAttachment;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface ServiceAttachmentRepository extends MongoRepository<ServiceAttachment, String> {

    List<ServiceAttachment> findByListingIdOrderByCreatedAtAsc(String listingId);

    void deleteByListingId(String listingId);
}
