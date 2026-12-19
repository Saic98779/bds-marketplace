package com.sidbi.bds.procurement.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "procurement_documents")
@CompoundIndex(name = "ix_doc_owner", def = "{'ownerType': 1, 'ownerId': 1}")
@Getter
@Setter
public class ProcurementDocument extends BaseEntity {

    @Id
    private String id;

    private ProcEnums.OwnerType ownerType;

    private String ownerId;

    private String category;

    private String originalName;

    private String storedName;

    private String contentType;

    private Long fileSize;

    private String uploadedBy;

    private String uploaderRole;

    private String uploaderName;
}
