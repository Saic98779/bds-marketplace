package com.sidbi.bds.auth.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import com.sidbi.bds.common.crypto.EncryptedStringConverter;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.convert.ValueConverter;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "purchaser_profiles")
@Getter
@Setter
public class PurchaserProfile extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String userId;

    private String organisationName;

    private Enums.Constitution constitution;

    private Enums.PurchaserType purchaserType;

    private String contactPerson;

    private String designation;

    @ValueConverter(EncryptedStringConverter.class)
    private String pan;

    @ValueConverter(EncryptedStringConverter.class)
    private String gstin;

    @ValueConverter(EncryptedStringConverter.class)
    private String udyamNumber;

    private String industrySector;

    private String businessActivity;

    @ValueConverter(EncryptedStringConverter.class)
    private String addressLine;

    private String city;

    private String state;

    private String district;

    private String pincode;

    private String website;
}
