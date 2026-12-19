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
import java.util.ArrayList;
import java.util.List;

@Document(collection = "quotations")
@CompoundIndexes({
    @CompoundIndex(name = "ix_quotation_rfq_seller", def = "{'rfqId': 1, 'sellerId': 1}"),
    @CompoundIndex(name = "ix_quotation_seller_status", def = "{'sellerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_quotation_buyer_status", def = "{'buyerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_quotation_rfq_status", def = "{'rfqId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_quotation_submitted", def = "{'submittedAt': 1}")
})
@Getter
@Setter
public class Quotation extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String quotationNumber;

    @Indexed
    private String rfqId;

    private String rfqNumber;

    private String rfqTitle;

    @Indexed
    private String sellerId;

    private String sellerName;

    @Indexed
    private String buyerId;

    private int versionNo;

    @Indexed
    private ProcEnums.QuotationStatus status;

    private String technicalProposal;

    private String methodology;

    private boolean scopeAccepted = true;

    private String scopeDeviations;

    private String deliverables;

    private Integer timelineDays;

    private String teamComposition;

    private String relevantExperience;

    private BigDecimal professionalFee;

    private BigDecimal taxPercent;

    private BigDecimal taxAmount;

    private BigDecimal otherExpenses;

    private BigDecimal totalAmount;

    private String paymentMilestones;

    private LocalDate validUntil;

    private LocalDateTime submittedAt;

    private LocalDateTime decisionAt;

    private String decisionRemarks;

    private boolean shortlisted;

    private List<QuotationItem> items = new ArrayList<>();
}
