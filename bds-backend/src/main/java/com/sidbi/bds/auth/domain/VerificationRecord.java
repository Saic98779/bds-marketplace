package com.sidbi.bds.auth.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "seller_verifications")
@Getter
@Setter
public class VerificationRecord {

    @Id
    private String id;

    @Indexed
    private String userId;

    private Enums.VerificationAction action;

    private Enums.UserStatus fromStatus;

    private Enums.UserStatus toStatus;

    private String remarks;

    private String actorId;

    private String actorName;

    private LocalDateTime createdAt = LocalDateTime.now();
}
