package com.sidbi.bds.procurement.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Document(collection = "work_orders")
@CompoundIndexes({
    @CompoundIndex(name = "ix_wo_seller_status", def = "{'sellerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_wo_buyer_status", def = "{'buyerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_wo_engagement_created", def = "{'engagementId': 1, 'createdAt': 1}")
})
@Getter
@Setter
public class WorkOrder extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String workOrderNumber;

    @Indexed
    private String engagementId;

    private String engagementNumber;

    private String engagementTitle;

    private String sellerName;

    private String buyerName;

    @Indexed
    private String sellerId;

    @Indexed
    private String buyerId;

    @Indexed
    private ProcEnums.WorkOrderStatus status;

    private String requestRemarks;

    private LocalDateTime requestedAt;

    private String poReference;

    private LocalDate workOrderDate;

    private BigDecimal agreedValue;

    private LocalDate startDate;

    private LocalDate endDate;

    private String scopeSummary;

    private String terms;

    private String buyerRemarks;

    private LocalDateTime issuedAt;

    private LocalDateTime acknowledgedAt;

    private String declinedReason;
}
