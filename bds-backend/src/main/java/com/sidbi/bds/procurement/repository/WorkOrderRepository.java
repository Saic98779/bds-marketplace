package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.WorkOrder;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;

public interface WorkOrderRepository extends MongoRepository<WorkOrder, String> {

    List<WorkOrder> findByEngagementIdOrderByCreatedAtDesc(String engagementId);

    boolean existsByEngagementIdAndStatusIn(String engagementId, Collection<ProcEnums.WorkOrderStatus> statuses);

    long countByBuyerIdAndStatus(String buyerId, ProcEnums.WorkOrderStatus status);

    long countBySellerIdAndStatus(String sellerId, ProcEnums.WorkOrderStatus status);
}
