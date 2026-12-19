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

@Document(collection = "rfqs")
@CompoundIndexes({
    @CompoundIndex(name = "ix_rfq_buyer_status", def = "{'buyerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_rfq_status_deadline", def = "{'status': 1, 'submissionDeadline': 1}"),
    @CompoundIndex(name = "ix_rfq_created", def = "{'createdAt': 1}")
})
@Getter
@Setter
public class Rfq extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String rfqNumber;

    @Indexed
    private String buyerId;

    private String buyerName;

    private String title;

    private String categoryId;

    private String categoryName;

    private String subcategoryId;

    private String subcategoryName;

    private String description;

    private String scopeOfWork;

    private String deliverables;

    private String industry;

    private String projectState;

    private String projectDistrict;

    private String deliveryMode;

    private BigDecimal budgetMin;

    private BigDecimal budgetMax;

    private String expectedDuration;

    private Integer requiredExperience;

    private LocalDate expectedStartDate;

    private LocalDateTime submissionDeadline;

    private ProcEnums.DistributionMode distributionMode;

    private String sourceListingId;

    private String sourceListingTitle;

    @Indexed
    private ProcEnums.RfqStatus status;

    private LocalDateTime publishedAt;

    private LocalDateTime closedAt;

    private String statusRemarks;

    private String selectedQuotationId;
}
