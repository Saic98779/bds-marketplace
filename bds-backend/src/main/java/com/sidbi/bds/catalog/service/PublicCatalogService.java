package com.sidbi.bds.catalog.service;

import com.sidbi.bds.catalog.domain.CatalogEnums;
import com.sidbi.bds.catalog.domain.CatalogSeller;
import com.sidbi.bds.catalog.domain.ServiceListing;
import com.sidbi.bds.catalog.dto.ListingDtos;
import com.sidbi.bds.catalog.domain.ServiceAttachment;
import com.sidbi.bds.catalog.repository.CatalogSellerRepository;
import com.sidbi.bds.catalog.repository.ServiceAttachmentRepository;
import com.sidbi.bds.catalog.repository.ServiceCategoryRepository;
import com.sidbi.bds.catalog.repository.ServiceListingRepository;
import com.sidbi.bds.common.api.PageRequestFactory;
import com.sidbi.bds.common.api.PageResponse;
import com.sidbi.bds.common.client.dto.ListingSummary;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.util.Search;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PublicCatalogService {

    private final ServiceListingRepository listingRepository;
    private final ServiceAttachmentRepository attachmentRepository;
    private final ServiceCategoryRepository categoryRepository;
    private final CatalogSellerRepository sellerRepository;
    private final CatalogSellerService sellerService;
    private final MongoTemplate mongoTemplate;
    private final ListingMapper mapper;

    public record ServiceFilter(
            String q,
            String categoryId,
            String subcategoryId,
            String state,
            CatalogEnums.DeliveryMode deliveryMode,
            CatalogEnums.PricingModel pricingModel,
            Integer minExperience,
            BigDecimal maxFee,
            String sellerId,
            Boolean featured,
            String industry,
            String sort
    ) {
    }

    @Transactional(readOnly = true)
    public PageResponse<ListingDtos.ListingCard> search(ServiceFilter filter, int page, int size) {
        Sort sort = switch (filter.sort() == null ? "" : filter.sort()) {
            case "experience" -> Sort.by(Sort.Order.desc("experienceYears").nullsLast());
            case "recent" -> Sort.by(Sort.Direction.DESC, "publishedAt");
            case "feeAsc" -> Sort.by(Sort.Order.asc("indicativeFee").nullsLast());
            case "feeDesc" -> Sort.by(Sort.Order.desc("indicativeFee").nullsLast());
            case "popular" -> Sort.by(Sort.Direction.DESC, "enquiryCount", "viewCount");
            case "location" -> Sort.by(Sort.Order.asc("state").nullsLast(), Sort.Order.asc("title"));
            default -> Sort.by(Sort.Order.desc("featured"), Sort.Order.desc("enquiryCount"), Sort.Order.desc("publishedAt"));
        };
        var pageable = PageRequestFactory.of(page, size, sort);
        Query query = buildQuery(filter);
        long total = mongoTemplate.count(query, ServiceListing.class);
        List<ServiceListing> content = mongoTemplate.find(query.with(pageable), ServiceListing.class);
        Page<ServiceListing> result = new PageImpl<>(content, pageable, total);
        Map<String, CatalogSeller> sellers = sellerService.lookup(result.getContent().stream().map(ServiceListing::getSellerId).distinct().toList());
        return PageResponse.of(result, l -> mapper.card(l, sellers.get(l.getSellerId())));
    }

    @Transactional
    public ListingDtos.ListingDetail detail(String id) {
        ServiceListing listing = listingRepository.findById(id).orElseThrow(() -> BusinessException.notFound("Service not found"));
        CatalogSeller seller = sellerService.find(listing.getSellerId());
        if (!ListingMapper.isPublic(listing, seller)) {
            throw BusinessException.notFound("Service not found");
        }
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(id)),
                new Update().inc("viewCount", 1), ServiceListing.class);
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        return mapper.detail(listing, seller, attachments);
    }

    @Transactional(readOnly = true)
    public ListingDtos.PublicStats stats() {
        long publicCount = mongoTemplate.count(
                Query.query(Criteria.where("status").is(CatalogEnums.ListingStatus.APPROVED)), ServiceListing.class);
        long activeSellers = sellerRepository.countByActiveTrue();
        return new ListingDtos.PublicStats(publicCount, activeSellers,
                categoryRepository.findByActiveTrueOrderByDisplayOrderAscNameAsc().size());
    }

    @Transactional(readOnly = true)
    public ListingSummary summary(String id) {
        ServiceListing listing = listingRepository.findById(id).orElseThrow(() -> BusinessException.notFound("Service not found"));
        CatalogSeller seller = sellerService.find(listing.getSellerId());
        return new ListingSummary(listing.getId(), listing.getReferenceNo(), listing.getTitle(), listing.getSellerId(), listing.getSellerName(),
                listing.getCategoryId(), listing.getCategoryName(),
                listing.getSubcategoryId(), listing.getSubcategoryName(),
                listing.getDeliveryMode() == null ? null : listing.getDeliveryMode().name(),
                listing.getStatus().name(), ListingMapper.isPublic(listing, seller));
    }

    @Transactional
    public void recordEnquiry(String id) {
        mongoTemplate.updateFirst(Query.query(Criteria.where("_id").is(id)),
                new Update().inc("enquiryCount", 1), ServiceListing.class);
    }

    @Transactional(readOnly = true)
    public List<String> sellersForCategory(String categoryId, String subcategoryId) {
        List<Criteria> parts = new ArrayList<>();
        parts.add(Criteria.where("status").is(CatalogEnums.ListingStatus.APPROVED));
        // Only sellers with active CatalogSeller records
        Query activeSellersQuery = Query.query(Criteria.where("active").is(true));
        activeSellersQuery.fields().include("sellerId");
        List<String> activeSellers = mongoTemplate.find(activeSellersQuery, CatalogSeller.class)
                .stream().map(CatalogSeller::getSellerId).toList();
        parts.add(Criteria.where("sellerId").in(activeSellers));
        if (categoryId != null) {
            parts.add(Criteria.where("categoryId").is(categoryId));
        }
        if (subcategoryId != null) {
            parts.add(Criteria.where("subcategoryId").is(subcategoryId));
        }
        Criteria criteria = new Criteria().andOperator(parts);
        return mongoTemplate.find(new Query(criteria), ServiceListing.class)
                .stream().map(ServiceListing::getSellerId).distinct().toList();
    }

    private Query buildQuery(ServiceFilter filter) {
        List<Criteria> parts = new ArrayList<>();
        parts.add(Criteria.where("status").is(CatalogEnums.ListingStatus.APPROVED));
        // Only approved+active sellers
        Query activeSellerQ = Query.query(Criteria.where("active").is(true));
        activeSellerQ.fields().include("sellerId");
        List<String> activeSellers = mongoTemplate.find(activeSellerQ, CatalogSeller.class)
                .stream().map(CatalogSeller::getSellerId).toList();
        parts.add(Criteria.where("sellerId").in(activeSellers));
        if (filter.q() != null && !filter.q().isBlank()) {
            String regex = "(?i).*" + java.util.regex.Pattern.quote(filter.q()) + ".*";
            parts.add(new Criteria().orOperator(
                    Criteria.where("title").regex(regex),
                    Criteria.where("shortDescription").regex(regex),
                    Criteria.where("description").regex(regex),
                    Criteria.where("tags").regex(regex),
                    Criteria.where("sellerName").regex(regex),
                    Criteria.where("categoryName").regex(regex)));
        }
        if (filter.categoryId() != null && !filter.categoryId().isBlank()) {
            parts.add(Criteria.where("categoryId").is(filter.categoryId()));
        }
        if (filter.subcategoryId() != null && !filter.subcategoryId().isBlank()) {
            parts.add(Criteria.where("subcategoryId").is(filter.subcategoryId()));
        }
        if (filter.state() != null && !filter.state().isBlank()) {
            parts.add(new Criteria().orOperator(
                    Criteria.where("state").is(filter.state()),
                    Criteria.where("serviceLocations").regex(".*" + java.util.regex.Pattern.quote(filter.state()) + ".*"),
                    Criteria.where("deliveryMode").is(CatalogEnums.DeliveryMode.ONLINE)));
        }
        if (filter.deliveryMode() != null) {
            parts.add(Criteria.where("deliveryMode").is(filter.deliveryMode()));
        }
        if (filter.pricingModel() != null) {
            parts.add(Criteria.where("pricingModel").is(filter.pricingModel()));
        }
        if (filter.minExperience() != null) {
            parts.add(Criteria.where("experienceYears").gte(filter.minExperience()));
        }
        if (filter.maxFee() != null) {
            parts.add(Criteria.where("indicativeFee").lte(filter.maxFee()));
        }
        if (filter.sellerId() != null && !filter.sellerId().isBlank()) {
            parts.add(Criteria.where("sellerId").is(filter.sellerId()));
        }
        if (Boolean.TRUE.equals(filter.featured())) {
            parts.add(Criteria.where("featured").is(true));
        }
        if (filter.industry() != null && !filter.industry().isBlank()) {
            parts.add(Criteria.where("targetIndustries").regex("(?i).*" + java.util.regex.Pattern.quote(filter.industry()) + ".*"));
        }
        Criteria criteria = new Criteria().andOperator(parts);
        return new Query(criteria);
    }
}
