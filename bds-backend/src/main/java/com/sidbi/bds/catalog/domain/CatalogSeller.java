package com.sidbi.bds.catalog.domain;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "catalog_sellers")
@Getter
@Setter
public class CatalogSeller {

    @Id
    private String sellerId;

    private String sellerName;

    private String state;

    private boolean active;

    private Double averageRating;

    private Integer ratingCount;

    private LocalDateTime updatedAt;
}
