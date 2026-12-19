package com.sidbi.bds.auth.repository;

import com.sidbi.bds.auth.domain.SellerDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface SellerDocumentRepository extends MongoRepository<SellerDocument, String> {

    List<SellerDocument> findByUserIdOrderByCreatedAtDesc(String userId);

    Optional<SellerDocument> findByIdAndUserId(String id, String userId);
}
