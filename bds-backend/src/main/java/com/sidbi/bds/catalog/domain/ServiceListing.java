package com.sidbi.bds.catalog.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Document(collection = "service_listings")
@CompoundIndexes({
    @CompoundIndex(name = "ix_listing_status", def = "{'status': 1}"),
    @CompoundIndex(name = "ix_listing_seller_status", def = "{'sellerId': 1, 'status': 1}"),
    @CompoundIndex(name = "ix_listing_updated", def = "{'updatedAt': 1}")
})
@Getter
@Setter
public class ServiceListing extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String referenceNo;

    @Indexed
    private String sellerId;

    private String sellerName;

    private String title;

    @Indexed
    private String categoryId;

    private String categoryName;

    private String categoryIcon;

    private String subcategoryId;

    private String subcategoryName;

    private String shortDescription;

    private String description;

    private String scopeOfWork;

    private String deliverables;

    private String methodology;

    private String targetIndustries;

    private CatalogEnums.DeliveryMode deliveryMode;

    private String serviceLocations;

    private String state;

    private String district;

    private Integer experienceYears;

    private String estimatedDuration;

    private BigDecimal indicativeFee;

    private CatalogEnums.PricingModel pricingModel;

    private String tags;

    private CatalogEnums.ListingStatus status;

    private boolean featured;

    private long viewCount;

    private long enquiryCount;

    private LocalDateTime submittedAt;

    private LocalDateTime publishedAt;

    private LocalDateTime moderatedAt;

    private String moderatedBy;

    private String moderationRemarks;

    private String createdByAdmin;
}
