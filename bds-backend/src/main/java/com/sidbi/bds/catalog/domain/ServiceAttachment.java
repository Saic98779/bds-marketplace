package com.sidbi.bds.catalog.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "service_attachments")
@Getter
@Setter
public class ServiceAttachment extends BaseEntity {

    @Id
    private String id;

    @Indexed
    private String listingId;

    private String label;

    private String originalName;

    private String storedName;

    private String contentType;

    private Long fileSize;
}
