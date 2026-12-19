package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "quotation_versions")
@Getter
@Setter
public class QuotationVersion {

    @Id
    private String id;

    @Indexed
    private String quotationId;

    private int versionNo;

    private BigDecimal totalAmount;

    private String changeSummary;

    private String snapshot;

    private String createdBy;

    private LocalDateTime createdAt = LocalDateTime.now();
}
