package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "quotation_comparisons")
@Getter
@Setter
public class EvaluationCriterion {

    @Id
    private String id;

    @Indexed
    private String rfqId;

    private String name;

    private int weight;

    private int displayOrder;
}
