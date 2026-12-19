package com.sidbi.bds.notification.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "audit_logs")
@CompoundIndex(name = "ix_audit_entity", def = "{'entityType': 1, 'entityId': 1}")
@Getter
@Setter
public class AuditLog {

    @Id
    private String id;

    private String serviceName;

    @Indexed
    private String actorId;

    private String actorRole;

    private String actorName;

    private String action;

    private String entityType;

    private String entityId;

    private String details;

    private String ipAddress;

    @Indexed
    private LocalDateTime createdAt = LocalDateTime.now();
}
