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

@Document(collection = "engagements")
@CompoundIndexes({
    @CompoundIndex(name = "ix_engagement_seller_status", def = "{'sellerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_engagement_buyer_status", def = "{'buyerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_engagement_buyer_feedback", def = "{'buyerId': 1, 'status': 1, 'feedbackSubmitted': 1}"),
    @CompoundIndex(name = "ix_engagement_created", def = "{'createdAt': 1}")
})
@Getter
@Setter
public class Engagement extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String engagementNumber;

    @Indexed
    private String rfqId;

    private String rfqNumber;

    @Indexed(unique = true)
    private String quotationId;

    private String quotationNumber;

    @Indexed
    private String sellerId;

    private String sellerName;

    @Indexed
    private String buyerId;

    private String buyerName;

    private String title;

    private BigDecimal quotedValue;

    private BigDecimal contractValue;

    private LocalDate startDate;

    private LocalDate expectedEndDate;

    @Indexed
    private ProcEnums.EngagementStatus status;

    private int progressPercent;

    private String selectionRemarks;

    private LocalDateTime deliveredAt;

    private String deliveryNote;

    private Boolean deliveryConfirmed;

    private String deliveryRemarks;

    private LocalDateTime completedAt;

    private String cancelReason;

    private boolean feedbackSubmitted;
}
