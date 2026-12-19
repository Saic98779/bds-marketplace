package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "engagement_updates")
@Getter
@Setter
public class EngagementUpdate {

    @Id
    private String id;

    @Indexed
    private String engagementId;

    private ProcEnums.UpdateType updateType;

    private String message;

    private Integer progressPercent;

    private ProcEnums.EngagementStatus fromStatus;

    private ProcEnums.EngagementStatus toStatus;

    private String authorId;

    private String authorRole;

    private String authorName;

    private LocalDateTime createdAt = LocalDateTime.now();
}
