package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.Engagement;
import com.sidbi.bds.procurement.domain.ProcEnums;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EngagementRepository extends MongoRepository<Engagement, String> {

    Optional<Engagement> findByQuotationId(String quotationId);

    long countBySellerIdAndStatusIn(String sellerId, Collection<ProcEnums.EngagementStatus> statuses);

    long countByBuyerIdAndStatusIn(String buyerId, Collection<ProcEnums.EngagementStatus> statuses);

    long countByBuyerIdAndStatusAndFeedbackSubmittedFalse(String buyerId, ProcEnums.EngagementStatus status);

    long countBySellerId(String sellerId);

    List<Engagement> findTop5BySellerIdOrderByUpdatedAtDesc(String sellerId);

    List<Engagement> findTop5ByBuyerIdOrderByUpdatedAtDesc(String buyerId);
    // Aggregate queries are via MongoTemplate in EngagementService
}
