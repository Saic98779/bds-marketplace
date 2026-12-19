package com.sidbi.bds.catalog.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "listing_moderations")
@Getter
@Setter
public class ListingModeration {

    @Id
    private String id;

    @Indexed
    private String listingId;

    private CatalogEnums.ModerationAction action;

    private CatalogEnums.ListingStatus fromStatus;

    private CatalogEnums.ListingStatus toStatus;

    private String remarks;

    private String actorId;

    private String actorName;

    private String actorRole;

    private LocalDateTime createdAt = LocalDateTime.now();
}
