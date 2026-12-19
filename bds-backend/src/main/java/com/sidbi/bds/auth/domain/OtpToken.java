package com.sidbi.bds.auth.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "otp_tokens")
@CompoundIndex(name = "ix_otp_target", def = "{'targetHash': 1, 'purpose': 1}")
@Getter
@Setter
public class OtpToken {

    @Id
    private String id;

    private String targetHash;

    private Enums.OtpPurpose purpose;

    private String codeHash;

    @Indexed(sparse = true)
    private String challengeHash;

    private String userId;

    private LocalDateTime expiresAt;

    private int attempts;

    private boolean consumed;

    private boolean verified;

    private LocalDateTime createdAt = LocalDateTime.now();
}
