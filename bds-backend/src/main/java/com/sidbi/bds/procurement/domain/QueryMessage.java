package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "messages")
@Getter
@Setter
public class QueryMessage {

    @Id
    private String id;

    @Indexed
    private String ticketId;

    private String senderId;

    private String senderRole;

    private String senderName;

    private String body;

    private boolean systemGenerated;

    private LocalDateTime createdAt = LocalDateTime.now();
}
