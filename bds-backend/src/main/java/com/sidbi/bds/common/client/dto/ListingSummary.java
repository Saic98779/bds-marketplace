package com.sidbi.bds.common.client.dto;

public record ListingSummary(
        String id,
        String referenceNo,
        String title,
        String sellerId,
        String sellerName,
        String categoryId,
        String categoryName,
        String subcategoryId,
        String subcategoryName,
        String deliveryMode,
        String status,
        boolean publiclyVisible
) {
}
