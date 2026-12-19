package com.sidbi.bds.catalog.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "service_subcategories")
@Getter
@Setter
public class ServiceSubcategory extends BaseEntity {

    @Id
    private String id;

    @Indexed
    private String categoryId;

    private String name;

    private String description;

    private int displayOrder;

    private boolean active = true;
}
