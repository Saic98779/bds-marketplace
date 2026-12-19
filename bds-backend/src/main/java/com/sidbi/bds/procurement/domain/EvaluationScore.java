package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "evaluation_scores")
@Getter
@Setter
public class EvaluationScore {

    @Id
    private String id;

    @Indexed
    private String rfqId;

    private String quotationId;

    private String criterionId;

    private BigDecimal score;

    private String scoredBy;

    private LocalDateTime scoredAt = LocalDateTime.now();
}
