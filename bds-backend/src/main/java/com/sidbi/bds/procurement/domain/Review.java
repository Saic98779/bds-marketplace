package com.sidbi.bds.procurement.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

@Document(collection = "reviews")
@Getter
@Setter
public class Review extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true)
    private String engagementId;

    private String engagementNumber;

    private String engagementTitle;

    @Indexed
    private String sellerId;

    private String sellerName;

    private String buyerId;

    private String buyerName;

    private int rating;

    private boolean delivered;

    private String title;

    private String reviewText;

    private boolean visible = true;

    private String moderationRemarks;

    private List<FeedbackAnswer> answers = new ArrayList<>();
}
