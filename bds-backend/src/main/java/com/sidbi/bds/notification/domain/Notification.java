package com.sidbi.bds.notification.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "notifications")
@CompoundIndex(name = "ix_notification_recipient", def = "{'recipientId': 1, 'readAt': 1}")
@Getter
@Setter
public class Notification {

    public enum DeliveryStatus {
        NOT_REQUIRED,
        PENDING,
        SENT,
        FAILED,
        SKIPPED
    }

    @Id
    private String id;

    @Indexed
    private String recipientId;

    private String templateCode;

    private String category;

    private String severity;

    private String title;

    private String message;

    private String linkUrl;

    private LocalDateTime readAt;

    private DeliveryStatus emailStatus = DeliveryStatus.NOT_REQUIRED;

    private String emailError;

    @Indexed
    private LocalDateTime createdAt = LocalDateTime.now();
}
