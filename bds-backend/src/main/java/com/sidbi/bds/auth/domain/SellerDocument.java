package com.sidbi.bds.auth.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "seller_documents")
@Getter
@Setter
public class SellerDocument extends BaseEntity {

    @Id
    private String id;

    @Indexed
    private String userId;

    private Enums.DocumentType documentType;

    private String originalName;

    private String storedName;

    private String contentType;

    private Long fileSize;

    private String checksum;

    private boolean verified;

    private String verifiedBy;

    private LocalDateTime verifiedAt;

    private String remarks;
}
