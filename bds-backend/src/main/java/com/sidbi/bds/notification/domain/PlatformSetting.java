package com.sidbi.bds.notification.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "platform_settings")
@Getter
@Setter
public class PlatformSetting extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String key;

    private String value;

    private String group;

    private String description;

    private boolean publicSetting;
}
