package com.sidbi.bds.catalog.service;

import com.sidbi.bds.catalog.domain.CatalogEnums.ListingStatus;
import com.sidbi.bds.catalog.domain.CatalogEnums.ModerationAction;
import com.sidbi.bds.catalog.domain.CatalogSeller;
import com.sidbi.bds.catalog.domain.ListingModeration;
import com.sidbi.bds.catalog.domain.ServiceAttachment;
import com.sidbi.bds.catalog.domain.ServiceCategory;
import com.sidbi.bds.catalog.domain.ServiceListing;
import com.sidbi.bds.catalog.domain.ServiceSubcategory;
import com.sidbi.bds.catalog.dto.ListingDtos;
import com.sidbi.bds.catalog.repository.ListingModerationRepository;
import com.sidbi.bds.catalog.repository.ServiceAttachmentRepository;
import com.sidbi.bds.catalog.repository.ServiceListingRepository;
import com.sidbi.bds.catalog.repository.ServiceSubcategoryRepository;
import com.sidbi.bds.common.api.PageRequestFactory;
import com.sidbi.bds.common.api.PageResponse;
import com.sidbi.bds.common.client.NotificationClient;
import com.sidbi.bds.common.client.dto.NotificationRequest;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.security.AuthUser;
import com.sidbi.bds.common.security.CurrentUser;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.common.storage.FileStorageService;
import com.sidbi.bds.common.storage.StoredFile;
import com.sidbi.bds.common.util.Csv;
import com.sidbi.bds.common.util.References;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.bson.Document;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ListingService {

    private static final Set<ListingStatus> SELLER_EDITABLE = EnumSet.of(ListingStatus.DRAFT, ListingStatus.CORRECTION_REQUESTED,
            ListingStatus.REJECTED, ListingStatus.APPROVED, ListingStatus.DEACTIVATED, ListingStatus.SUBMITTED);
    private static final int MAX_ATTACHMENTS = 10;

    private final ServiceListingRepository listingRepository;
    private final ServiceAttachmentRepository attachmentRepository;
    private final ServiceSubcategoryRepository subcategoryRepository;
    private final ListingModerationRepository moderationRepository;
    private final CategoryService categoryService;
    private final CatalogSellerService sellerService;
    private final FileStorageService storage;
    private final NotificationClient notificationClient;
    private final MongoTemplate mongoTemplate;
    private final ListingMapper mapper;

    @Transactional(readOnly = true)
    public PageResponse<ListingDtos.ListingCard> mine(ListingStatus status, String q, int page, int size) {
        String sellerId = CurrentUser.scopeId();
        List<Criteria> parts = new ArrayList<>();
        if (sellerId != null) {
            parts.add(Criteria.where("sellerId").is(sellerId));
        }
        if (status != null) {
            parts.add(Criteria.where("status").is(status));
        }
        if (q != null && !q.isBlank()) {
            parts.add(Criteria.where("title").regex("(?i).*" + java.util.regex.Pattern.quote(q) + ".*"));
        }
        Criteria criteria = parts.isEmpty() ? new Criteria() : new Criteria().andOperator(parts);
        Query query = new Query(criteria);
        var pageable = PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"));
        long total = mongoTemplate.count(query, ServiceListing.class);
        List<ServiceListing> content = mongoTemplate.find(query.with(pageable), ServiceListing.class);
        Page<ServiceListing> result = new PageImpl<>(content, pageable, total);
        if (sellerId == null) {
            return PageResponse.of(result, l -> mapper.card(l, sellerService.find(l.getSellerId())));
        }
        CatalogSeller seller = sellerService.find(sellerId);
        return PageResponse.of(result, l -> mapper.card(l, seller));
    }

    @Transactional(readOnly = true)
    public ListingDtos.ListingDetail mineDetail(String id) {
        ServiceListing listing = owned(id);
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        return mapper.detail(listing, sellerService.find(listing.getSellerId()), attachments);
    }

    @Transactional
    public ListingDtos.ListingDetail create(ListingDtos.ListingRequest request) {
        CatalogSeller seller = sellerService.requirePublishingSeller();
        ServiceListing listing = new ServiceListing();
        listing.setSellerId(seller.getSellerId());
        listing.setSellerName(seller.getSellerName());
        listing.setStatus(ListingStatus.DRAFT);
        apply(listing, request);
        listingRepository.save(listing);
        listing.setReferenceNo(References.of("SVC", listing.getId()));
        listingRepository.save(listing);
        record(listing, ModerationAction.CREATED, null, ListingStatus.DRAFT, null);
        if (Boolean.TRUE.equals(request.submit())) {
            submitInternal(listing);
        }
        notificationClient.audit("LISTING_CREATED", "SERVICE_LISTING", listing.getId(), listing.getTitle());
        return mapper.detail(listing, seller, List.of());
    }

    @Transactional
    public ListingDtos.ListingDetail update(String id, ListingDtos.ListingRequest request) {
        CatalogSeller seller = sellerService.requirePublishingSeller();
        ServiceListing listing = owned(id);
        if (!SELLER_EDITABLE.contains(listing.getStatus())) {
            throw BusinessException.conflict("Listing cannot be edited while it is " + listing.getStatus().name().toLowerCase().replace('_', ' '));
        }
        ListingStatus previous = listing.getStatus();
        apply(listing, request);
        if (previous == ListingStatus.APPROVED) {
            listing.setStatus(ListingStatus.SUBMITTED);
            listing.setSubmittedAt(LocalDateTime.now());
            record(listing, ModerationAction.UPDATED, previous, ListingStatus.SUBMITTED, "Published listing updated; re-moderation required");
            notifyModerators(listing);
        } else {
            record(listing, ModerationAction.UPDATED, previous, previous, null);
        }
        listingRepository.save(listing);
        if (Boolean.TRUE.equals(request.submit()) && listing.getStatus() != ListingStatus.SUBMITTED) {
            submitInternal(listing);
        }
        notificationClient.audit("LISTING_UPDATED", "SERVICE_LISTING", id, listing.getTitle());
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        return mapper.detail(listing, seller, attachments);
    }

    @Transactional
    public ListingDtos.ListingDetail submit(String id) {
        CatalogSeller seller = sellerService.requirePublishingSeller();
        ServiceListing listing = owned(id);
        if (listing.getStatus() != ListingStatus.DRAFT && listing.getStatus() != ListingStatus.CORRECTION_REQUESTED
                && listing.getStatus() != ListingStatus.REJECTED && listing.getStatus() != ListingStatus.DEACTIVATED) {
            throw BusinessException.conflict("Listing has already been submitted");
        }
        submitInternal(listing);
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        return mapper.detail(listing, seller, attachments);
    }

    @Transactional
    public ListingDtos.ListingDetail deactivate(String id, String remarks) {
        ServiceListing listing = owned(id);
        if (listing.getStatus() == ListingStatus.DEACTIVATED) {
            throw BusinessException.conflict("Listing is already deactivated");
        }
        ListingStatus previous = listing.getStatus();
        listing.setStatus(ListingStatus.DEACTIVATED);
        listingRepository.save(listing);
        record(listing, ModerationAction.DEACTIVATED, previous, ListingStatus.DEACTIVATED, remarks);
        notificationClient.audit("LISTING_DEACTIVATED", "SERVICE_LISTING", id, remarks);
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        return mapper.detail(listing, sellerService.find(listing.getSellerId()), attachments);
    }

    @Transactional
    public void delete(String id) {
        ServiceListing listing = owned(id);
        if (listing.getStatus() != ListingStatus.DRAFT) {
            throw BusinessException.conflict("Only draft listings can be deleted. Deactivate the listing instead.");
        }
        List<ServiceAttachment> attachments = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id);
        attachments.forEach(a -> storage.delete(folder(id), a.getStoredName()));
        attachmentRepository.deleteByListingId(id);
        listingRepository.delete(listing);
        notificationClient.audit("LISTING_DELETED", "SERVICE_LISTING", id, listing.getTitle());
    }

    @Transactional
    public ListingDtos.AttachmentResponse addAttachment(String id, String label, MultipartFile file) {
        ServiceListing listing = CurrentUser.get().isAdmin() ? listing(id) : owned(id);
        long attachmentCount = attachmentRepository.findByListingIdOrderByCreatedAtAsc(id).size();
        if (attachmentCount >= MAX_ATTACHMENTS) {
            throw BusinessException.badRequest("A listing can have at most " + MAX_ATTACHMENTS + " attachments");
        }
        StoredFile stored = storage.store(file, folder(id));
        ServiceAttachment attachment = new ServiceAttachment();
        attachment.setListingId(id);
        attachment.setLabel(label == null || label.isBlank() ? stored.originalName() : label.trim());
        attachment.setOriginalName(stored.originalName());
        attachment.setStoredName(stored.storedName());
        attachment.setContentType(stored.contentType());
        attachment.setFileSize(stored.size());
        attachmentRepository.save(attachment);
        notificationClient.audit("LISTING_ATTACHMENT_ADDED", "SERVICE_LISTING", id, stored.originalName());
        return mapper.attachment(attachment);
    }

    @Transactional
    public void removeAttachment(String id, String attachmentId) {
        owned(id);
        ServiceAttachment attachment = attachmentRepository.findById(attachmentId)
                .filter(a -> id.equals(a.getListingId()))
                .orElseThrow(() -> BusinessException.notFound("Attachment not found"));
        storage.delete(folder(id), attachment.getStoredName());
        attachmentRepository.delete(attachment);
        notificationClient.audit("LISTING_ATTACHMENT_REMOVED", "SERVICE_LISTING", id, attachment.getOriginalName());
    }

    @Transactional(readOnly = true)
    public ResponseEntity<Resource> downloadAttachment(String id, String attachmentId) {
        AuthUser user = CurrentUser.get();
        ServiceListing listing = listing(id);
        boolean owner = user.isSeller() && listing.getSellerId().equals(user.userId());
        boolean visible = ListingMapper.isPublic(listing, sellerService.find(listing.getSellerId()));
        if (!owner && !user.isAdmin() && !visible) {
            throw BusinessException.notFound("Attachment not found");
        }
        ServiceAttachment attachment = attachmentRepository.findById(attachmentId)
                .filter(a -> id.equals(a.getListingId()))
                .orElseThrow(() -> BusinessException.notFound("Attachment not found"));
        return storage.download(folder(id), attachment.getStoredName(), attachment.getOriginalName(), attachment.getContentType());
    }

    @Transactional(readOnly = true)
    public List<ListingDtos.ModerationResponse> history(String id) {
        AuthUser user = CurrentUser.get();
        if (!user.isAdmin()) {
            owned(id);
        } else {
            listing(id);
        }
        return moderationRepository.findByListingIdOrderByCreatedAtDesc(id).stream().map(mapper::moderation).toList();
    }

    @Transactional(readOnly = true)
    public ListingDtos.SellerListingStats sellerStats() {
        String sellerId = CurrentUser.subjectId();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (ListingStatus status : ListingStatus.values()) {
            byStatus.put(status.name(), 0L);
        }
        long total = 0, views = 0, enquiries = 0;
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(Criteria.where("sellerId").is(sellerId)),
                        Aggregation.group("status")
                                .count().as("count")
                                .sum("viewCount").as("views")
                                .sum("enquiryCount").as("enquiries")
                ), ServiceListing.class, Document.class).getMappedResults()) {
            String status = String.valueOf(doc.get("_id"));
            long count = ((Number) doc.get("count")).longValue();
            byStatus.put(status, count);
            total += count;
            views += ((Number) doc.get("views")).longValue();
            enquiries += ((Number) doc.get("enquiries")).longValue();
        }
        long pending = byStatus.get("SUBMITTED") + byStatus.get("UNDER_REVIEW");
        return new ListingDtos.SellerListingStats(total, byStatus.get("APPROVED"), pending, views, enquiries, byStatus);
    }

    void apply(ServiceListing listing, ListingDtos.ListingRequest request) {
        listing.setTitle(request.title().trim());
        if (request.categoryId() != null) {
            ServiceCategory category = categoryService.category(request.categoryId());
            if (!category.isActive()) {
                throw BusinessException.badRequest("Selected category is not active");
            }
            ServiceSubcategory subcategory = null;
            if (request.subcategoryId() != null) {
                subcategory = subcategoryRepository.findByIdAndCategoryId(request.subcategoryId(), category.getId())
                        .orElseThrow(() -> BusinessException.badRequest("Subcategory does not belong to the selected category"));
            }
            listing.setCategoryId(category.getId());
            listing.setCategoryName(category.getName());
            listing.setCategoryIcon(category.getIcon());
            listing.setSubcategoryId(subcategory != null ? subcategory.getId() : null);
            listing.setSubcategoryName(subcategory != null ? subcategory.getName() : null);
        }
        listing.setShortDescription(request.shortDescription());
        listing.setDescription(request.description());
        listing.setScopeOfWork(request.scopeOfWork());
        listing.setDeliverables(request.deliverables());
        listing.setMethodology(request.methodology());
        listing.setTargetIndustries(Csv.join(request.targetIndustries()));
        listing.setDeliveryMode(request.deliveryMode());
        listing.setServiceLocations(Csv.join(request.serviceLocations()));
        listing.setState(request.state());
        listing.setDistrict(request.district());
        listing.setExperienceYears(request.experienceYears());
        listing.setEstimatedDuration(request.estimatedDuration());
        listing.setIndicativeFee(request.indicativeFee());
        listing.setPricingModel(request.pricingModel());
        listing.setTags(Csv.join(request.tags()));
        listingRepository.save(listing);
    }

    void submitInternal(ServiceListing listing) {
        validateForSubmission(listing);
        ListingStatus previous = listing.getStatus();
        listing.setStatus(ListingStatus.SUBMITTED);
        listing.setSubmittedAt(LocalDateTime.now());
        listingRepository.save(listing);
        record(listing, ModerationAction.SUBMITTED, previous, ListingStatus.SUBMITTED, null);
        notifyModerators(listing);
    }

    void record(ServiceListing listing, ModerationAction action, ListingStatus from, ListingStatus to, String remarks) {
        AuthUser user = CurrentUser.find().orElse(null);
        ListingModeration moderation = new ListingModeration();
        moderation.setListingId(listing.getId());
        moderation.setAction(action);
        moderation.setFromStatus(from);
        moderation.setToStatus(to);
        moderation.setRemarks(remarks);
        if (user != null) {
            moderation.setActorId(user.userId());
            moderation.setActorName(user.name());
            moderation.setActorRole(user.role().name());
        } else {
            moderation.setActorName("System");
            moderation.setActorRole("SYSTEM");
        }
        moderationRepository.save(moderation);
    }

    ServiceListing listing(String id) {
        return listingRepository.findById(id).orElseThrow(() -> BusinessException.notFound("Service listing not found"));
    }

    private ServiceListing owned(String id) {
        ServiceListing listing = listing(id);
        if (!CurrentUser.owns(listing.getSellerId())) {
            throw BusinessException.notFound("Service listing not found");
        }
        return listing;
    }

    private void validateForSubmission(ServiceListing listing) {
        List<String> missing = new ArrayList<>();
        if (blank(listing.getCategoryId())) {
            missing.add("category");
        }
        if (blank(listing.getDescription()) || listing.getDescription().length() < 20) {
            missing.add("description (minimum 20 characters)");
        }
        if (blank(listing.getScopeOfWork())) {
            missing.add("scope of work");
        }
        if (blank(listing.getDeliverables())) {
            missing.add("deliverables");
        }
        if (listing.getDeliveryMode() != null && listing.getDeliveryMode() != com.sidbi.bds.catalog.domain.CatalogEnums.DeliveryMode.ONLINE
                && blank(listing.getServiceLocations()) && blank(listing.getState())) {
            missing.add("service location");
        }
        if (!missing.isEmpty()) {
            throw BusinessException.unprocessable("Complete the following before submitting for approval: " + String.join(", ", missing));
        }
        ServiceCategory category = categoryService.category(listing.getCategoryId());
        for (String field : Csv.split(category.getMandatoryFields())) {
            Object value = switch (field) {
                case "experienceYears" -> listing.getExperienceYears();
                case "estimatedDuration" -> listing.getEstimatedDuration();
                case "indicativeFee" -> listing.getIndicativeFee();
                case "methodology" -> listing.getMethodology();
                case "targetIndustries" -> listing.getTargetIndustries();
                case "subcategory" -> listing.getSubcategoryId();
                default -> "ok";
            };
            if (value == null || (value instanceof String s && s.isBlank())) {
                missing.add(field);
            }
        }
        if (!missing.isEmpty()) {
            throw BusinessException.unprocessable("Complete the following before submitting for approval: " + String.join(", ", missing));
        }
    }

    private void notifyModerators(ServiceListing listing) {
        notificationClient.notify(NotificationRequest.toAdmins(Permission.LISTING_MODERATE.name(), "LISTING_SUBMITTED", "LISTING",
                "/admin/listings/" + listing.getId(), Map.of("title", listing.getTitle(), "seller", nz(listing.getSellerName()),
                        "reference", nz(listing.getReferenceNo()))));
    }

    static String folder(String listingId) {
        return "listings/" + listingId;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }
}
