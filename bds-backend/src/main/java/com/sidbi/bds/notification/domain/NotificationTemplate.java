package com.sidbi.bds.notification.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "notification_templates")
@Getter
@Setter
public class NotificationTemplate extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String code;

    private String category;

    private String severity;

    private String title;

    private String message;

    private boolean emailEnabled;

    private boolean smsEnabled;

    private boolean active = true;

    private String description;
}
