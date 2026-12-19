package com.sidbi.bds.catalog.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "service_categories")
@Getter
@Setter
public class ServiceCategory extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String code;

    private String name;

    private String description;

    private String icon;

    private int displayOrder;

    private boolean active = true;

    private String mandatoryFields;

    private String eligibilityRules;
}
