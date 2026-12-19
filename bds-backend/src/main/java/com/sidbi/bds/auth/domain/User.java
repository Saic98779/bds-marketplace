package com.sidbi.bds.auth.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import com.sidbi.bds.common.crypto.EncryptedStringConverter;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.common.security.Role;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

@Document(collection = "users")
@Getter
@Setter
public class User extends BaseEntity {

    @Id
    private String id;

    private String fullName;

    @ValueConverter(EncryptedStringConverter.class)
    private String email;

    @Indexed(unique = true)
    private String emailHash;

    @ValueConverter(EncryptedStringConverter.class)
    private String mobile;

    @Indexed(unique = true, sparse = true)
    private String mobileHash;

    private String passwordHash;

    private Role role;

    private Enums.UserStatus status;

    @Indexed(unique = true, sparse = true)
    private String referenceNo;

    private String designation;

    private boolean emailVerified;

    private boolean mobileVerified;

    private int failedAttempts;

    private LocalDateTime lockedUntil;

    private LocalDateTime lastLoginAt;

    private LocalDateTime passwordChangedAt;

    private boolean mustChangePassword;

    private boolean emailAlerts = true;

    private boolean catalogSyncPending;

    private String createdByAdmin;

    private String statusRemarks;

    private LocalDateTime statusChangedAt;

    private Set<Permission> permissions = EnumSet.noneOf(Permission.class);

    public boolean isLocked() {
        return lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now());
    }
}
