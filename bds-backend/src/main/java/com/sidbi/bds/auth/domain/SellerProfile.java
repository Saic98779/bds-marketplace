package com.sidbi.bds.auth.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import com.sidbi.bds.common.crypto.EncryptedStringConverter;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Document(collection = "seller_profiles")
@Getter
@Setter
public class SellerProfile extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String userId;

    private String organisationName;

    private Enums.Constitution constitution;

    @ValueConverter(EncryptedStringConverter.class)
    private String pan;

    private String panHash;

    @ValueConverter(EncryptedStringConverter.class)
    private String gstin;

    @ValueConverter(EncryptedStringConverter.class)
    private String udyamNumber;

    @ValueConverter(EncryptedStringConverter.class)
    private String addressLine;

    private String city;

    private String state;

    private String district;

    private String pincode;

    private Enums.ProviderType providerType;

    private String categoryIds;

    private String categoryNames;

    private String expertise;

    private String industries;

    private Integer yearsExperience;

    private Integer teamSize;

    private String geographicCoverage;

    private String deliveryModes;

    private String website;

    private String introduction;

    private Integer yearEstablished;

    private String certifications;

    private String teamProfile;

    private String previousAssignments;

    private String clientReferences;

    private Double averageRating;

    private Integer ratingCount;

    private LocalDateTime verifiedAt;

    private String verifiedBy;

    private LocalDate reverificationDue;

    private boolean featured;
}
