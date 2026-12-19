package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.Rfq;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface RfqRepository extends MongoRepository<Rfq, String> {

    List<Rfq> findByStatusInAndSubmissionDeadlineBefore(Collection<ProcEnums.RfqStatus> statuses, LocalDateTime before);

    List<Rfq> findTop5ByBuyerIdOrderByCreatedAtDesc(String buyerId);

    long countByBuyerId(String buyerId);

    long countByBuyerIdAndStatusIn(String buyerId, Collection<ProcEnums.RfqStatus> statuses);
    // Aggregate queries (countGroupedByStatus, countByCategory etc.) are via MongoTemplate in RfqService
}
