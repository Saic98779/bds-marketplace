package com.sidbi.bds.procurement.service;

import com.sidbi.bds.common.api.PageRequestFactory;
import com.sidbi.bds.common.api.PageResponse;
import com.sidbi.bds.common.client.CatalogClient;
import com.sidbi.bds.common.client.NotificationClient;
import com.sidbi.bds.common.client.dto.CategoryRef;
import com.sidbi.bds.common.client.dto.ListingSummary;
import com.sidbi.bds.common.client.dto.NotificationRequest;
import com.sidbi.bds.common.client.dto.UserSummary;
import com.sidbi.bds.common.exception.BusinessException;
import com.sidbi.bds.common.security.AuthUser;
import com.sidbi.bds.common.security.CurrentUser;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.common.util.References;
import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.ProcEnums.RfqStatus;
import com.sidbi.bds.procurement.domain.Quotation;
import com.sidbi.bds.procurement.domain.Rfq;
import com.sidbi.bds.procurement.domain.RfqInvitation;
import com.sidbi.bds.procurement.dto.RfqDtos;
import com.sidbi.bds.procurement.repository.QuotationRepository;
import com.sidbi.bds.procurement.repository.RfqInvitationRepository;
import com.sidbi.bds.procurement.repository.RfqRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.bson.Document;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RfqService {

    private static final int MAX_INVITES = 25;
    private static final int RECOMMENDED_LIMIT = 10;
    private static final DateTimeFormatter DEADLINE = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    private final RfqRepository rfqRepository;
    private final RfqInvitationRepository invitationRepository;
    private final QuotationRepository quotationRepository;
    private final CatalogClient catalogClient;
    private final NotificationClient notificationClient;
    private final DocumentService documentService;
    private final ActorGuard guard;
    private final ProcMapper mapper;
    private final MongoTemplate mongoTemplate;

    public record RfqFilter(RfqStatus status, String q, String categoryId, String buyerId) {
    }

    @Transactional
    public RfqDtos.RfqDetail create(RfqDtos.RfqRequest request) {
        AuthUser buyer = guard.buyerActor(Permission.RFQ_CREATE);
        validate(request);
        Rfq rfq = new Rfq();
        rfq.setBuyerId(buyer.userId());
        rfq.setBuyerName(buyer.name());
        rfq.setStatus(RfqStatus.DRAFT);
        apply(rfq, request);
        rfqRepository.save(rfq);
        rfq.setRfqNumber(References.of("RFQ", rfq.getId()));
        rfqRepository.save(rfq);
        Set<String> sellerIds = new LinkedHashSet<>(request.sellerIds() == null ? List.of() : request.sellerIds());
        if (request.sourceListingId() != null) {
            ListingSummary listing = catalogClient.listing(request.sourceListingId());
            if (!listing.publiclyVisible()) {
                throw BusinessException.badRequest("The selected service is not currently available");
            }
            rfq.setSourceListingId(listing.id());
            rfq.setSourceListingTitle(listing.title());
            sellerIds.add(listing.sellerId());
            rfqRepository.save(rfq);
            catalogClient.recordEnquiry(listing.id());
        }
        if (!sellerIds.isEmpty() && rfq.getDistributionMode() != ProcEnums.DistributionMode.ADMIN_ASSISTED) {
            addInvitations(rfq, sellerIds, "BUYER", false);
        }
        notificationClient.audit("RFQ_CREATED", "RFQ", rfq.getId(), rfq.getRfqNumber());
        if (Boolean.TRUE.equals(request.publish())) {
            publishInternal(rfq);
        }
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail update(String id, RfqDtos.RfqRequest request) {
        guard.buyer(Permission.RFQ_CREATE);
        Rfq rfq = ownedByBuyer(id);
        if (rfq.getStatus() != RfqStatus.DRAFT) {
            throw BusinessException.conflict("Only draft RFQs can be edited. Use extend deadline or invite providers for published RFQs.");
        }
        validate(request);
        apply(rfq, request);
        rfqRepository.save(rfq);
        if (request.sellerIds() != null && rfq.getDistributionMode() == ProcEnums.DistributionMode.SELECTED) {
            List<RfqInvitation> existing = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
            existing.stream()
                    .filter(i -> !request.sellerIds().contains(i.getSellerId()))
                    .forEach(invitationRepository::delete);
            addInvitations(rfq, request.sellerIds(), "BUYER", false);
        }
        notificationClient.audit("RFQ_UPDATED", "RFQ", id, null);
        if (Boolean.TRUE.equals(request.publish())) {
            publishInternal(rfq);
        }
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail publish(String id) {
        guard.buyer(Permission.RFQ_CREATE);
        Rfq rfq = ownedByBuyer(id);
        if (rfq.getStatus() != RfqStatus.DRAFT) {
            throw BusinessException.conflict("RFQ has already been submitted");
        }
        publishInternal(rfq);
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail invite(String id, List<String> sellerIds) {
        guard.buyer(Permission.RFQ_CREATE);
        Rfq rfq = ownedByBuyer(id);
        if (!RfqStatus.OPEN_FOR_QUOTES.contains(rfq.getStatus()) || deadlinePassed(rfq)) {
            throw BusinessException.conflict("Providers can be invited only while the RFQ is open for quotations");
        }
        addInvitations(rfq, sellerIds, "BUYER", true);
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail extendDeadline(String id, RfqDtos.ExtendDeadlineRequest request) {
        guard.buyer(Permission.RFQ_CREATE);
        Rfq rfq = ownedByBuyer(id);
        if (!RfqStatus.ACTIVE.contains(rfq.getStatus()) && rfq.getStatus() != RfqStatus.NO_RESPONSE) {
            throw BusinessException.conflict("Deadline can be extended only for active RFQs");
        }
        if (!request.submissionDeadline().isAfter(rfq.getSubmissionDeadline())) {
            throw BusinessException.badRequest("New deadline must be later than the current deadline");
        }
        rfq.setSubmissionDeadline(request.submissionDeadline());
        if (rfq.getStatus() == RfqStatus.NO_RESPONSE || rfq.getStatus() == RfqStatus.UNDER_EVALUATION) {
            rfq.setStatus(quotationRepository.countByRfqIdAndStatusIn(rfq.getId(), ProcEnums.QuotationStatus.VISIBLE_TO_BUYER) > 0
                    ? RfqStatus.RESPONSES_RECEIVED : RfqStatus.PUBLISHED);
        }
        rfqRepository.save(rfq);
        List<RfqInvitation> invitations = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
        invitations.forEach(i -> i.setReminderSent(false));
        invitationRepository.saveAll(invitations);
        notifySellers(rfq, invitations.stream().map(RfqInvitation::getSellerId).toList(), "RFQ_DEADLINE_EXTENDED");
        notificationClient.audit("RFQ_DEADLINE_EXTENDED", "RFQ", id, request.submissionDeadline().toString());
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail cancel(String id, String reason) {
        guard.buyer(null);
        Rfq rfq = ownedByBuyer(id);
        if (rfq.getStatus() == RfqStatus.PROVIDER_SELECTED || rfq.getStatus() == RfqStatus.CLOSED || rfq.getStatus() == RfqStatus.CANCELLED) {
            throw BusinessException.conflict("RFQ cannot be cancelled in its current status");
        }
        rfq.setStatus(RfqStatus.CANCELLED);
        rfq.setStatusRemarks(reason);
        rfq.setClosedAt(LocalDateTime.now());
        rfqRepository.save(rfq);
        mongoTemplate.updateMulti(
                Query.query(new Criteria().andOperator(
                        Criteria.where("rfqId").is(id),
                        Criteria.where("status").in(ProcEnums.QuotationStatus.LIVE)
                )),
                new Update()
                        .set("status", ProcEnums.QuotationStatus.REJECTED)
                        .set("decisionAt", LocalDateTime.now())
                        .set("decisionRemarks", "RFQ cancelled by purchaser: " + reason),
                Quotation.class);
        List<RfqInvitation> invitations = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
        notifySellers(rfq, invitations.stream().map(RfqInvitation::getSellerId).toList(), "RFQ_CANCELLED");
        notificationClient.audit("RFQ_CANCELLED", "RFQ", id, reason);
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.RfqDetail close(String id, String remarks) {
        guard.buyer(null);
        Rfq rfq = ownedByBuyer(id);
        if (rfq.getStatus() == RfqStatus.CLOSED || rfq.getStatus() == RfqStatus.CANCELLED || rfq.getStatus() == RfqStatus.DRAFT) {
            throw BusinessException.conflict("RFQ cannot be closed in its current status");
        }
        if (rfq.getStatus() != RfqStatus.PROVIDER_SELECTED) {
            mongoTemplate.updateMulti(
                    Query.query(new Criteria().andOperator(
                            Criteria.where("rfqId").is(id),
                            Criteria.where("status").in(ProcEnums.QuotationStatus.LIVE)
                    )),
                    new Update()
                            .set("status", ProcEnums.QuotationStatus.REJECTED)
                            .set("decisionAt", LocalDateTime.now())
                            .set("decisionRemarks", "RFQ closed without selection"),
                    Quotation.class);
        }
        rfq.setStatus(RfqStatus.CLOSED);
        rfq.setStatusRemarks(remarks);
        rfq.setClosedAt(LocalDateTime.now());
        rfqRepository.save(rfq);
        notificationClient.audit("RFQ_CLOSED", "RFQ", id, remarks);
        return buyerDetailOf(rfq);
    }

    @Transactional
    public RfqDtos.DocumentResponse addAttachment(String id, String category, MultipartFile file) {
        Rfq rfq = ownedByBuyer(id);
        if (rfq.getStatus() == RfqStatus.CLOSED || rfq.getStatus() == RfqStatus.CANCELLED) {
            throw BusinessException.conflict("Attachments cannot be added to a closed RFQ");
        }
        return documentService.upload(ProcEnums.OwnerType.RFQ, id, category, file);
    }

    @Transactional(readOnly = true)
    public PageResponse<RfqDtos.RfqSummary> buyerList(RfqStatus status, String q, int page, int size) {
        String buyerId = CurrentUser.scopeId();
        return list(new RfqFilter(status, q, null, buyerId), page, size);
    }

    @Transactional(readOnly = true)
    public RfqDtos.RfqDetail buyerDetail(String id) {
        return buyerDetailOf(ownedByBuyer(id));
    }

    @Transactional(readOnly = true)
    public List<RfqDtos.RecommendedSeller> recommended(String categoryId, String subcategoryId) {
        List<String> ids = catalogClient.sellersForCategory(categoryId, subcategoryId);
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<String, UserSummary> summaries = guard.summaries(ids);
        return ids.stream()
                .map(summaries::get)
                .filter(s -> s != null && s.active() && s.permissions() != null && s.permissions().contains(Permission.RFQ_RESPOND.name()))
                .sorted((a, b) -> Double.compare(nz(b.averageRating()), nz(a.averageRating())))
                .limit(RECOMMENDED_LIMIT)
                .map(s -> new RfqDtos.RecommendedSeller(s.id(), s.displayName(), s.state(), s.district(), s.averageRating(), s.ratingCount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<RfqDtos.RfqSummary> sellerInbox(RfqStatus status, ProcEnums.InvitationStatus invitationStatus, String q, int page, int size) {
        String sellerId = CurrentUser.scopeId();
        var pageable = PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "publishedAt"));

        List<Criteria> parts = buildCriteria(new RfqFilter(status, q, null, null));
        parts.add(Criteria.where("status").ne(RfqStatus.DRAFT));

        if (sellerId != null) {
            // Load rfqIds where this seller is invited (optionally filtered by invitation status)
            List<Criteria> invParts = new ArrayList<>();
            invParts.add(Criteria.where("sellerId").is(sellerId));
            if (invitationStatus != null) {
                invParts.add(Criteria.where("status").is(invitationStatus));
            }
            Query invQuery = new Query(new Criteria().andOperator(invParts));
            invQuery.fields().include("rfqId");
            List<String> rfqIds = mongoTemplate.find(invQuery, RfqInvitation.class)
                    .stream().map(RfqInvitation::getRfqId).distinct().toList();
            if (rfqIds.isEmpty()) {
                return PageResponse.empty(page, size);
            }
            parts.add(Criteria.where("_id").in(rfqIds));
        } else if (invitationStatus != null) {
            Query invQuery = Query.query(Criteria.where("status").is(invitationStatus));
            invQuery.fields().include("rfqId");
            List<String> rfqIds = mongoTemplate.find(invQuery, RfqInvitation.class)
                    .stream().map(RfqInvitation::getRfqId).distinct().toList();
            if (!rfqIds.isEmpty()) {
                parts.add(Criteria.where("_id").in(rfqIds));
            }
        }

        Criteria criteria = new Criteria().andOperator(parts);
        Query query = new Query(criteria);
        long total = mongoTemplate.count(query, Rfq.class);
        List<Rfq> content = mongoTemplate.find(query.with(pageable), Rfq.class);
        Page<Rfq> result = new PageImpl<>(content, pageable, total);
        List<String> rfqIds = content.stream().map(Rfq::getId).toList();
        Map<String, Long> qCounts = quotationCounts(rfqIds);
        Map<String, RfqInvitation> invBySeller = sellerId == null ? Map.of() : sellerInvitationsByRfq(rfqIds, sellerId);
        Map<String, Quotation> qtBySeller = sellerId == null ? Map.of() : latestSellerQuotationsByRfq(rfqIds, sellerId);
        return PageResponse.of(result, r -> mapper.rfq(r, 0,
                qCounts.getOrDefault(r.getId(), 0L),
                invBySeller.get(r.getId()),
                qtBySeller.get(r.getId())));
    }

    @Transactional
    public RfqDtos.RfqDetail sellerDetail(String id) {
        String sellerId = CurrentUser.scopeId();
        Rfq rfq = rfq(id);
        if (sellerId == null) {
            return mapper.rfqDetail(mapper.rfq(rfq, 0, 0, null, null), rfq, documentService.list(ProcEnums.OwnerType.RFQ, id), List.of());
        }
        RfqInvitation invitation = invitationRepository.findByRfqIdAndSellerId(id, sellerId)
                .orElseThrow(() -> BusinessException.notFound("RFQ not found"));
        if (rfq.getStatus() == RfqStatus.DRAFT) {
            throw BusinessException.notFound("RFQ not found");
        }
        if (invitation.getStatus() == ProcEnums.InvitationStatus.INVITED) {
            invitation.setStatus(ProcEnums.InvitationStatus.VIEWED);
            invitation.setViewedAt(LocalDateTime.now());
            invitationRepository.save(invitation);
        }
        Quotation mine = quotationRepository.findFirstByRfqIdAndSellerIdOrderByIdDesc(id, sellerId).orElse(null);
        RfqDtos.RfqSummary summary = mapper.rfq(rfq, 0,
                quotationRepository.countByRfqIdAndStatusIn(id, ProcEnums.QuotationStatus.VISIBLE_TO_BUYER),
                invitation, mine);
        return mapper.rfqDetail(summary, rfq, documentService.list(ProcEnums.OwnerType.RFQ, id), List.of());
    }

    @Transactional
    public RfqDtos.RfqDetail decline(String id, String reason) {
        String sellerId = guard.sellerActor(null).userId();
        Rfq rfq = rfq(id);
        RfqInvitation invitation = invitationRepository.findByRfqIdAndSellerId(id, sellerId)
                .orElseThrow(() -> BusinessException.notFound("RFQ not found"));
        if (invitation.getStatus() == ProcEnums.InvitationStatus.RESPONDED) {
            throw BusinessException.conflict("You have already submitted a quotation for this RFQ");
        }
        invitation.setStatus(ProcEnums.InvitationStatus.DECLINED);
        invitation.setDeclineReason(reason);
        invitation.setRespondedAt(LocalDateTime.now());
        invitationRepository.save(invitation);
        notificationClient.notify(rfq.getBuyerId(), "RFQ_DECLINED", "RFQ", "/buyer/rfqs/" + id,
                Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle(), "seller", nzs(invitation.getSellerName()), "reason", reason));
        notificationClient.audit("RFQ_DECLINED", "RFQ", id, reason);
        return sellerDetail(id);
    }

    @Transactional(readOnly = true)
    public PageResponse<RfqDtos.RfqSummary> adminList(RfqFilter filter, int page, int size) {
        guard.admin(Permission.RFQ_MONITOR);
        return list(filter, page, size);
    }

    @Transactional(readOnly = true)
    public RfqDtos.RfqDetail adminDetail(String id) {
        guard.admin(Permission.RFQ_MONITOR);
        return buyerDetailOf(rfq(id));
    }

    @Transactional
    public RfqDtos.RfqDetail adminInvite(String id, List<String> sellerIds) {
        guard.admin(Permission.RFQ_MONITOR);
        Rfq rfq = rfq(id);
        if (rfq.getStatus() != RfqStatus.SUBMITTED && !RfqStatus.OPEN_FOR_QUOTES.contains(rfq.getStatus())) {
            throw BusinessException.conflict("Providers can be matched only for submitted or open RFQs");
        }
        if (deadlinePassed(rfq)) {
            throw BusinessException.conflict("RFQ deadline has passed. Ask the purchaser to extend the deadline.");
        }
        boolean wasSubmitted = rfq.getStatus() == RfqStatus.SUBMITTED;
        addInvitations(rfq, sellerIds, "ADMIN", !wasSubmitted);
        if (wasSubmitted) {
            rfq.setStatus(RfqStatus.PUBLISHED);
            rfq.setPublishedAt(LocalDateTime.now());
            rfqRepository.save(rfq);
            List<RfqInvitation> invitations = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
            notifySellers(rfq, invitations.stream().map(RfqInvitation::getSellerId).toList(), "RFQ_INVITATION");
            notificationClient.notify(rfq.getBuyerId(), "RFQ_PUBLISHED", "RFQ", "/buyer/rfqs/" + id,
                    Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle(), "count", String.valueOf(invitations.size())));
        }
        notificationClient.audit("RFQ_ADMIN_MATCHED", "RFQ", id, sellerIds.toString());
        return buyerDetailOf(rfq);
    }

    PageResponse<RfqDtos.RfqSummary> list(RfqFilter filter, int page, int size) {
        var pageable = PageRequestFactory.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<Criteria> parts = buildCriteria(filter);
        Criteria criteria = parts.isEmpty() ? new Criteria() : new Criteria().andOperator(parts);
        Query query = new Query(criteria);
        long total = mongoTemplate.count(query, Rfq.class);
        List<Rfq> content = mongoTemplate.find(query.with(pageable), Rfq.class);
        Page<Rfq> result = new PageImpl<>(content, pageable, total);
        List<String> rfqIds = content.stream().map(Rfq::getId).toList();
        Map<String, Long> qCounts = quotationCounts(rfqIds);
        Map<String, Long> iCounts = invitationCounts(rfqIds);
        return PageResponse.of(result, r -> mapper.rfq(r,
                (int) (long) iCounts.getOrDefault(r.getId(), 0L),
                qCounts.getOrDefault(r.getId(), 0L),
                null, null));
    }

    RfqDtos.RfqDetail buyerDetailOf(Rfq rfq) {
        long count = quotationRepository.countByRfqIdAndStatusIn(rfq.getId(), ProcEnums.QuotationStatus.VISIBLE_TO_BUYER);
        List<RfqInvitation> invitations = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
        Map<String, UserSummary> sellers = guard.summaries(invitations.stream().map(RfqInvitation::getSellerId).toList());
        List<RfqDtos.InvitationResponse> invitationResponses = invitations.stream()
                .map(i -> mapper.invitation(i, sellers.get(i.getSellerId())))
                .toList();
        return mapper.rfqDetail(mapper.rfq(rfq, invitations.size(), count, null, null), rfq,
                documentService.list(ProcEnums.OwnerType.RFQ, rfq.getId()), invitationResponses);
    }

    Rfq rfq(String id) {
        return rfqRepository.findById(id).orElseThrow(() -> BusinessException.notFound("RFQ not found"));
    }

    Rfq ownedByBuyer(String id) {
        Rfq rfq = rfq(id);
        if (!CurrentUser.owns(rfq.getBuyerId())) {
            throw BusinessException.notFound("RFQ not found");
        }
        return rfq;
    }

    private void publishInternal(Rfq rfq) {
        if (deadlinePassed(rfq)) {
            throw BusinessException.badRequest("Submission deadline must be in the future");
        }
        if (rfq.getDistributionMode() == ProcEnums.DistributionMode.ADMIN_ASSISTED) {
            rfq.setStatus(RfqStatus.SUBMITTED);
            rfqRepository.save(rfq);
            notificationClient.notify(NotificationRequest.toAdmins(Permission.RFQ_MONITOR.name(), "RFQ_ADMIN_ASSIST", "RFQ",
                    "/admin/rfqs/" + rfq.getId(), Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle(), "buyer", nzs(rfq.getBuyerName()))));
            notificationClient.notify(rfq.getBuyerId(), "RFQ_SUBMITTED", "RFQ", "/buyer/rfqs/" + rfq.getId(),
                    Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle()));
            notificationClient.audit("RFQ_SUBMITTED", "RFQ", rfq.getId(), "admin-assisted");
            return;
        }
        if (rfq.getDistributionMode() == ProcEnums.DistributionMode.RECOMMENDED) {
            List<String> recommended = recommended(rfq.getCategoryId(), rfq.getSubcategoryId()).stream().map(RfqDtos.RecommendedSeller::sellerId).toList();
            if (recommended.isEmpty() && rfq.getSubcategoryId() != null) {
                recommended = recommended(rfq.getCategoryId(), null).stream().map(RfqDtos.RecommendedSeller::sellerId).toList();
            }
            addInvitations(rfq, recommended, "SYSTEM", false);
        }
        List<RfqInvitation> invitations = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
        if (invitations.isEmpty()) {
            throw BusinessException.unprocessable("Select at least one verified provider, or choose administrator-assisted matching");
        }
        rfq.setStatus(RfqStatus.PUBLISHED);
        rfq.setPublishedAt(LocalDateTime.now());
        rfqRepository.save(rfq);
        notifySellers(rfq, invitations.stream().map(RfqInvitation::getSellerId).toList(), "RFQ_INVITATION");
        notificationClient.notify(rfq.getBuyerId(), "RFQ_PUBLISHED", "RFQ", "/buyer/rfqs/" + rfq.getId(),
                Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle(), "count", String.valueOf(invitations.size())));
        notificationClient.audit("RFQ_PUBLISHED", "RFQ", rfq.getId(), invitations.size() + " providers invited");
    }

    private void addInvitations(Rfq rfq, Collection<String> sellerIds, String invitedBy, boolean notify) {
        if (sellerIds == null || sellerIds.isEmpty()) {
            return;
        }
        List<RfqInvitation> existingList = invitationRepository.findByRfqIdOrderByInvitedAtAsc(rfq.getId());
        Set<String> existing = new LinkedHashSet<>(existingList.stream().map(RfqInvitation::getSellerId).toList());
        List<String> fresh = sellerIds.stream().filter(id -> !existing.contains(id)).distinct().toList();
        if (fresh.isEmpty()) {
            return;
        }
        if (existing.size() + fresh.size() > MAX_INVITES) {
            throw BusinessException.badRequest("An RFQ can be shared with at most " + MAX_INVITES + " providers");
        }
        Map<String, UserSummary> summaries = guard.summaries(fresh);
        if (summaries.isEmpty()) {
            throw BusinessException.conflict("Provider details could not be verified. Please try again.");
        }
        List<RfqInvitation> toSave = new ArrayList<>();
        List<String> added = new ArrayList<>();
        for (String sellerId : fresh) {
            UserSummary s = summaries.get(sellerId);
            if (s == null || !"SELLER".equals(s.role())) {
                throw BusinessException.badRequest("Provider " + sellerId + " was not found");
            }
            if (!s.active() || s.permissions() == null || !s.permissions().contains(Permission.RFQ_RESPOND.name())) {
                throw BusinessException.badRequest(s.displayName() + " is not an approved and active provider");
            }
            RfqInvitation invitation = new RfqInvitation();
            invitation.setRfqId(rfq.getId());
            invitation.setSellerId(sellerId);
            invitation.setSellerName(s.displayName());
            invitation.setInvitedBy(invitedBy);
            toSave.add(invitation);
            added.add(sellerId);
        }
        invitationRepository.saveAll(toSave);
        if (notify && !added.isEmpty()) {
            notifySellers(rfq, added, "RFQ_INVITATION");
            notificationClient.audit("RFQ_PROVIDERS_INVITED", "RFQ", rfq.getId(), added.toString());
        }
    }

    private void notifySellers(Rfq rfq, List<String> sellerIds, String template) {
        if (sellerIds.isEmpty()) {
            return;
        }
        notificationClient.notify(NotificationRequest.to(sellerIds, template, "RFQ", "/seller/rfqs/" + rfq.getId(),
                Map.of("rfq", rfq.getRfqNumber(), "title", rfq.getTitle(), "buyer", nzs(rfq.getBuyerName()),
                        "deadline", rfq.getSubmissionDeadline().format(DEADLINE), "reason", nzs(rfq.getStatusRemarks()))));
    }

    private void validate(RfqDtos.RfqRequest request) {
        if (request.budgetMin() != null && request.budgetMax() != null && request.budgetMin().compareTo(request.budgetMax()) > 0) {
            throw BusinessException.badRequest("Minimum budget cannot exceed maximum budget");
        }
        if (request.submissionDeadline().isAfter(LocalDateTime.now().plusDays(180))) {
            throw BusinessException.badRequest("Submission deadline cannot be more than 180 days away");
        }
        if (request.submissionDeadline().isBefore(LocalDateTime.now().plusHours(1))) {
            throw BusinessException.badRequest("Allow at least one hour for providers to respond");
        }
        if (request.distributionMode() == ProcEnums.DistributionMode.SELECTED
                && (request.sellerIds() == null || request.sellerIds().isEmpty()) && request.sourceListingId() == null
                && Boolean.TRUE.equals(request.publish())) {
            throw BusinessException.badRequest("Select at least one provider to share this RFQ with");
        }
    }

    private void apply(Rfq rfq, RfqDtos.RfqRequest request) {
        CategoryRef category = catalogClient.resolveCategory(request.categoryId(), request.subcategoryId());
        rfq.setTitle(request.title().trim());
        rfq.setCategoryId(category.categoryId());
        rfq.setCategoryName(category.categoryName());
        rfq.setSubcategoryId(category.subcategoryId());
        rfq.setSubcategoryName(category.subcategoryName());
        rfq.setDescription(request.description());
        rfq.setScopeOfWork(request.scopeOfWork());
        rfq.setDeliverables(request.deliverables());
        rfq.setIndustry(request.industry());
        rfq.setProjectState(request.projectState());
        rfq.setProjectDistrict(request.projectDistrict());
        rfq.setDeliveryMode(request.deliveryMode() == null || request.deliveryMode().isBlank() ? null : request.deliveryMode());
        rfq.setBudgetMin(request.budgetMin());
        rfq.setBudgetMax(request.budgetMax());
        rfq.setExpectedDuration(request.expectedDuration());
        rfq.setRequiredExperience(request.requiredExperience());
        rfq.setExpectedStartDate(request.expectedStartDate());
        rfq.setSubmissionDeadline(request.submissionDeadline());
        rfq.setDistributionMode(request.distributionMode());
    }

    static boolean deadlinePassed(Rfq rfq) {
        return rfq.getSubmissionDeadline().isBefore(LocalDateTime.now());
    }

    private List<Criteria> buildCriteria(RfqFilter filter) {
        List<Criteria> parts = new ArrayList<>();
        if (filter.status() != null) {
            parts.add(Criteria.where("status").is(filter.status()));
        }
        if (filter.categoryId() != null && !filter.categoryId().isBlank()) {
            parts.add(Criteria.where("categoryId").is(filter.categoryId()));
        }
        if (filter.buyerId() != null && !filter.buyerId().isBlank()) {
            parts.add(Criteria.where("buyerId").is(filter.buyerId()));
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            String regex = "(?i).*" + java.util.regex.Pattern.quote(filter.q()) + ".*";
            parts.add(new Criteria().orOperator(
                    Criteria.where("title").regex(regex),
                    Criteria.where("rfqNumber").regex(regex),
                    Criteria.where("categoryName").regex(regex),
                    Criteria.where("buyerName").regex(regex)));
        }
        return parts;
    }

    private static double nz(Double value) {
        return value == null ? 0 : value;
    }

    private static String nzs(String value) {
        return value == null ? "" : value;
    }

    private Map<String, Long> quotationCounts(List<String> rfqIds) {
        if (rfqIds.isEmpty()) return Map.of();
        Map<String, Long> result = new HashMap<>();
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(new Criteria().andOperator(
                                Criteria.where("rfqId").in(rfqIds),
                                Criteria.where("status").in(ProcEnums.QuotationStatus.VISIBLE_TO_BUYER)
                        )),
                        Aggregation.group("rfqId").count().as("count")
                ), Quotation.class, Document.class).getMappedResults()) {
            result.put(String.valueOf(doc.get("_id")), ((Number) doc.get("count")).longValue());
        }
        return result;
    }

    private Map<String, Long> invitationCounts(List<String> rfqIds) {
        if (rfqIds.isEmpty()) return Map.of();
        Map<String, Long> result = new HashMap<>();
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(Criteria.where("rfqId").in(rfqIds)),
                        Aggregation.group("rfqId").count().as("count")
                ), RfqInvitation.class, Document.class).getMappedResults()) {
            result.put(String.valueOf(doc.get("_id")), ((Number) doc.get("count")).longValue());
        }
        return result;
    }

    private Map<String, RfqInvitation> sellerInvitationsByRfq(List<String> rfqIds, String sellerId) {
        return mongoTemplate.find(
                Query.query(new Criteria().andOperator(
                        Criteria.where("rfqId").in(rfqIds),
                        Criteria.where("sellerId").is(sellerId)
                )), RfqInvitation.class).stream()
                .collect(Collectors.toMap(RfqInvitation::getRfqId, i -> i, (a, b) -> a));
    }

    private Map<String, Quotation> latestSellerQuotationsByRfq(List<String> rfqIds, String sellerId) {
        Map<String, Quotation> result = new HashMap<>();
        mongoTemplate.find(
                Query.query(new Criteria().andOperator(
                        Criteria.where("rfqId").in(rfqIds),
                        Criteria.where("sellerId").is(sellerId)
                )).with(Sort.by(Sort.Direction.DESC, "id")),
                Quotation.class).forEach(q -> result.putIfAbsent(q.getRfqId(), q));
        return result;
    }
}
