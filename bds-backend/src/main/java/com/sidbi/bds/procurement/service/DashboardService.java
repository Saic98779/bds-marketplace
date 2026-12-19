package com.sidbi.bds.procurement.service;

import com.sidbi.bds.common.client.NotificationClient;
import com.sidbi.bds.common.client.dto.UserSummary;
import com.sidbi.bds.common.report.ReportExporter;
import com.sidbi.bds.common.report.ReportFormat;
import com.sidbi.bds.common.report.ReportTable;
import com.sidbi.bds.common.security.Permission;
import com.sidbi.bds.procurement.domain.Engagement;
import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.ProcEnums.EngagementStatus;
import com.sidbi.bds.procurement.domain.ProcEnums.QuotationStatus;
import com.sidbi.bds.procurement.domain.ProcEnums.RfqStatus;
import com.sidbi.bds.procurement.domain.QueryTicket;
import com.sidbi.bds.procurement.domain.Quotation;
import com.sidbi.bds.procurement.domain.Rfq;
import com.sidbi.bds.procurement.domain.RfqInvitation;
import com.sidbi.bds.procurement.domain.WorkOrder;
import com.sidbi.bds.procurement.dto.DashboardDtos;
import com.sidbi.bds.procurement.dto.RfqDtos;
import com.sidbi.bds.procurement.repository.QueryTicketRepository;
import com.sidbi.bds.procurement.repository.RfqRepository;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.DateOperators;
import org.springframework.data.mongodb.core.aggregation.Fields;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yy");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final EnumSet<QuotationStatus> SUBMITTED = EnumSet.of(QuotationStatus.SUBMITTED, QuotationStatus.UNDER_REVIEW,
            QuotationStatus.CLARIFICATION_REQUESTED, QuotationStatus.REVISED, QuotationStatus.SHORTLISTED, QuotationStatus.ACCEPTED,
            QuotationStatus.REJECTED, QuotationStatus.EXPIRED);

    private final RfqRepository rfqRepository;
    private final QueryTicketRepository ticketRepository;
    private final RfqService rfqService;
    private final QuotationService quotationService;
    private final EngagementService engagementService;
    private final ReportExporter exporter;
    private final NotificationClient notificationClient;
    private final ActorGuard guard;
    private final ProcMapper mapper;
    private final MongoTemplate mongoTemplate;

    @Transactional(readOnly = true)
    public DashboardDtos.SellerDashboard seller(String id) {
        Map<String, Long> invCounts = countsByStatus(RfqInvitation.class, "sellerId", id);
        long invitations = invCounts.values().stream().mapToLong(Long::longValue).sum();
        long responded = invCounts.getOrDefault(ProcEnums.InvitationStatus.RESPONDED.name(), 0L);
        Map<String, Long> quotCounts = countsByStatus(Quotation.class, "sellerId", id);
        long submitted = SUBMITTED.stream().mapToLong(s -> quotCounts.getOrDefault(s.name(), 0L)).sum();
        long accepted = quotCounts.getOrDefault(QuotationStatus.ACCEPTED.name(), 0L);
        Map<String, Long> engCounts = countsByStatus(Engagement.class, "sellerId", id);
        long activeEngagements = EngagementStatus.ACTIVE.stream().mapToLong(s -> engCounts.getOrDefault(s.name(), 0L)).sum();
        long completedEngagements = engCounts.getOrDefault(EngagementStatus.COMPLETED.name(), 0L);
        Map<String, Long> woCounts = countsByStatus(WorkOrder.class, "sellerId", id);
        long pendingWorkOrders = woCounts.getOrDefault(ProcEnums.WorkOrderStatus.REQUESTED.name(), 0L);
        long pending = countPendingInvitations(id);
        UserSummary summary = guard.summaries(List.of(id)).get(id);
        LocalDateTime since = YearMonth.now().minusMonths(5).atDay(1).atStartOfDay();
        List<DashboardDtos.TrendPoint> trend = buildTrend(
                monthlyCount(RfqInvitation.class, "invitedAt", Criteria.where("sellerId").is(id), since), 6);
        return new DashboardDtos.SellerDashboard(
                pending,
                invitations,
                submitted,
                accepted,
                activeEngagements,
                completedEngagements,
                pendingWorkOrders,
                countOpenTickets(id),
                summary != null ? summary.averageRating() : null,
                summary != null ? summary.ratingCount() : null,
                invitations == 0 ? 0 : round(responded * 100.0 / invitations),
                submitted == 0 ? 0 : round(accepted * 100.0 / submitted),
                trend,
                rfqService.sellerInbox(null, null, null, 0, 5).content(),
                quotationService.sellerList(null, null, null, 0, 5).content(),
                engagementService.list(null, null, 0, 5).content());
    }

    @Transactional(readOnly = true)
    public DashboardDtos.BuyerDashboard buyer(String id) {
        Map<String, Long> rfqCounts = countsByStatus(Rfq.class, "buyerId", id);
        long totalRfqs = rfqCounts.values().stream().mapToLong(Long::longValue).sum();
        long activeRfqs = RfqStatus.ACTIVE.stream().mapToLong(s -> rfqCounts.getOrDefault(s.name(), 0L)).sum();
        long comparisonPending = rfqCounts.getOrDefault(RfqStatus.RESPONSES_RECEIVED.name(), 0L)
                + rfqCounts.getOrDefault(RfqStatus.UNDER_EVALUATION.name(), 0L);
        Map<String, Long> quotCounts = countsByStatus(Quotation.class, "buyerId", id);
        long totalQuotations = SUBMITTED.stream().mapToLong(s -> quotCounts.getOrDefault(s.name(), 0L)).sum();
        long acceptedQuotations = quotCounts.getOrDefault(QuotationStatus.ACCEPTED.name(), 0L);
        Map<String, Long> engCounts = countsByStatus(Engagement.class, "buyerId", id);
        long activeEngagements = EngagementStatus.ACTIVE.stream().mapToLong(s -> engCounts.getOrDefault(s.name(), 0L)).sum();
        long completedEngagements = engCounts.getOrDefault(EngagementStatus.COMPLETED.name(), 0L);
        long deliveredEngagements = engCounts.getOrDefault(EngagementStatus.DELIVERED.name(), 0L);
        long pendingFeedback = mongoTemplate.count(Query.query(new Criteria().andOperator(
                Criteria.where("buyerId").is(id),
                Criteria.where("status").is(EngagementStatus.COMPLETED),
                Criteria.where("feedbackSubmitted").is(false)
        )), Engagement.class);
        Map<String, Long> woCounts = countsByStatus(WorkOrder.class, "buyerId", id);
        long pendingWorkOrders = woCounts.getOrDefault(ProcEnums.WorkOrderStatus.REQUESTED.name(), 0L);
        List<Rfq> recent = rfqRepository.findTop5ByBuyerIdOrderByCreatedAtDesc(id);
        Map<String, Long> recentCounts = quotationCounts(recent.stream().map(Rfq::getId).toList());
        List<RfqDtos.RfqSummary> recentRfqs = recent.stream()
                .map(r -> mapper.rfq(r, 0, recentCounts.getOrDefault(r.getId(), 0L), null, null)).toList();
        return new DashboardDtos.BuyerDashboard(
                totalRfqs,
                activeRfqs,
                totalQuotations,
                comparisonPending,
                acceptedQuotations,
                activeEngagements,
                completedEngagements,
                pendingWorkOrders,
                deliveredEngagements,
                pendingFeedback,
                countOpenTickets(id),
                recentRfqs,
                engagementService.list(null, null, 0, 5).content());
    }

    @Transactional(readOnly = true)
    public DashboardDtos.ProcurementStats stats() {
        guard.admin(Permission.ADMIN_DASHBOARD);
        Map<String, Long> rfqs = grouped(aggregateByStatus(Rfq.class), RfqStatus.values());
        Map<String, Long> quotations = grouped(aggregateByStatus(Quotation.class), QuotationStatus.values());
        Map<String, Long> engagements = grouped(aggregateByStatus(Engagement.class), EngagementStatus.values());
        long totalRfqs = rfqs.values().stream().mapToLong(Long::longValue).sum();
        long totalQuotations = quotations.values().stream().mapToLong(Long::longValue).sum() - quotations.get("DRAFT");
        long totalEngagements = engagements.values().stream().mapToLong(Long::longValue).sum();
        long decided = rfqs.get("PROVIDER_SELECTED") + rfqs.get("CLOSED");
        long published = totalRfqs - rfqs.get("DRAFT") - rfqs.get("SUBMITTED");
        long active = rfqs.get("SUBMITTED") + rfqs.get("PUBLISHED") + rfqs.get("RESPONSES_RECEIVED") + rfqs.get("UNDER_EVALUATION");
        long activeEngagements = engagements.get("SELECTED") + engagements.get("ENGAGEMENT_INITIATED") + engagements.get("IN_PROGRESS")
                + engagements.get("DELIVERED") + engagements.get("DISPUTED");
        YearMonth start = YearMonth.now().minusMonths(11);
        LocalDateTime from = start.atDay(1).atStartOfDay();
        Map<YearMonth, long[]> trend = new LinkedHashMap<>();
        for (int i = 0; i < 12; i++) {
            trend.put(start.plusMonths(i), new long[3]);
        }
        fillTrend(trend, monthlyCount(Rfq.class, "createdAt", null, from), 0);
        fillTrend(trend, monthlyCount(Quotation.class, "submittedAt",
                Criteria.where("status").ne(QuotationStatus.DRAFT), from), 1);
        fillTrend(trend, monthlyCount(Engagement.class, "createdAt", null, from), 2);
        List<DashboardDtos.MultiTrendPoint> monthly = new ArrayList<>();
        trend.forEach((m, v) -> monthly.add(new DashboardDtos.MultiTrendPoint(m.format(MONTH), v[0], v[1], v[2])));
        return new DashboardDtos.ProcurementStats(
                totalRfqs,
                active,
                totalQuotations,
                totalEngagements,
                activeEngagements,
                engagements.get("COMPLETED"),
                published == 0 ? 0 : round(decided * 100.0 / published),
                published == 0 ? 0 : round(totalQuotations * 1.0 / published),
                ticketRepository.countByTicketTypeAndStatusIn(ProcEnums.TicketType.GRIEVANCE, ProcEnums.TicketStatus.UNRESOLVED),
                ticketRepository.countByEscalatedTrueAndStatusIn(ProcEnums.TicketStatus.UNRESOLVED),
                ticketRepository.countByStatusInAndDueAtBefore(ProcEnums.TicketStatus.UNRESOLVED, LocalDateTime.now()),
                rfqs,
                quotations,
                engagements,
                counts(aggregateByField(Rfq.class, "categoryName")),
                counts(aggregateByField(Rfq.class, "projectState")),
                monthly);
    }

    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> rfqReport(RfqStatus status, String categoryId, ReportFormat format) {
        guard.admin(Permission.REPORT_VIEW);
        List<Rfq> rfqs = rfqRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> categoryId == null || categoryId.equals(r.getCategoryId()))
                .toList();
        List<String> rfqIds = rfqs.stream().map(Rfq::getId).toList();
        Map<String, Long> counts = quotationCounts(rfqIds);
        Map<String, Long> invCounts = invitationCounts(rfqIds);
        ReportTable table = new ReportTable("RFQ Report", "RFQ No.", "Title", "Category", "Purchaser", "State", "Distribution",
                "Invited", "Quotations", "Deadline", "Status", "Created On");
        for (Rfq r : rfqs) {
            table.row(r.getRfqNumber(), r.getTitle(), r.getCategoryName(), r.getBuyerName(), r.getProjectState(), r.getDistributionMode(),
                    invCounts.getOrDefault(r.getId(), 0L), counts.getOrDefault(r.getId(), 0L),
                    r.getSubmissionDeadline().format(DATE), r.getStatus(),
                    r.getCreatedAt() == null ? "" : r.getCreatedAt().format(DATE));
        }
        notificationClient.audit("REPORT_EXPORTED", "REPORT", "rfqs", format.name());
        return exporter.export(table, format, "rfq-report");
    }

    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> quotationReport(QuotationStatus status, ReportFormat format) {
        guard.admin(Permission.REPORT_VIEW);
        ReportTable table = new ReportTable("Quotation Response & Selection Report", "Quotation No.", "RFQ No.", "Requirement",
                "Provider", "Version", "Total (INR)", "Timeline (days)", "Valid Until", "Status", "Submitted On");
        for (Quotation q : mongoTemplate.find(new Query().with(Sort.by(Sort.Direction.DESC, "updatedAt")), Quotation.class)) {
            if (q.getStatus() == QuotationStatus.DRAFT || (status != null && q.getStatus() != status)) {
                continue;
            }
            table.row(q.getQuotationNumber(), q.getRfqNumber(), q.getRfqTitle(), q.getSellerName(), q.getVersionNo(),
                    q.getTotalAmount(), q.getTimelineDays(), q.getValidUntil() == null ? "" : q.getValidUntil().format(DATE), q.getStatus(),
                    q.getSubmittedAt() == null ? "" : q.getSubmittedAt().format(DATE));
        }
        notificationClient.audit("REPORT_EXPORTED", "REPORT", "quotations", format.name());
        return exporter.export(table, format, "quotation-report");
    }

    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> engagementReport(EngagementStatus status, ReportFormat format) {
        guard.admin(Permission.REPORT_VIEW);
        ReportTable table = new ReportTable("Engagement & Performance Report", "Engagement No.", "Title", "Provider", "Purchaser",
                "Quoted (INR)", "Declared Contract Value (INR)", "Start", "Expected End", "Progress %", "Status", "Delivery Confirmed", "Feedback");
        for (Engagement e : mongoTemplate.find(new Query().with(Sort.by(Sort.Direction.DESC, "updatedAt")), Engagement.class)) {
            if (status != null && e.getStatus() != status) {
                continue;
            }
            table.row(e.getEngagementNumber(), e.getTitle(), e.getSellerName(), e.getBuyerName(), e.getQuotedValue(), e.getContractValue(),
                    e.getStartDate() == null ? "" : e.getStartDate().format(DATE), e.getExpectedEndDate() == null ? "" : e.getExpectedEndDate().format(DATE),
                    e.getProgressPercent(), e.getStatus(), e.getDeliveryConfirmed() == null ? "-" : e.getDeliveryConfirmed() ? "Yes" : "No",
                    e.isFeedbackSubmitted() ? "Submitted" : "Pending");
        }
        notificationClient.audit("REPORT_EXPORTED", "REPORT", "engagements", format.name());
        return exporter.export(table, format, "engagement-report");
    }

    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> grievanceReport(ReportFormat format) {
        guard.admin(Permission.REPORT_VIEW);
        ReportTable table = new ReportTable("Grievance & Escalation Report", "Ticket", "Type", "Context", "Subject", "Raised By", "Role",
                "Priority", "Status", "Escalated", "Created On", "Resolved On");
        for (QueryTicket t : ticketRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))) {
            if (t.getTicketType() != ProcEnums.TicketType.GRIEVANCE && !t.isEscalated()) {
                continue;
            }
            table.row(t.getTicketNumber(), t.getTicketType(), t.getContextReference() == null ? t.getContextType() : t.getContextReference(),
                    t.getSubject(), t.getRaisedByName(), t.getRaisedByRole(), t.getPriority(), t.getStatus(), t.isEscalated() ? "Yes" : "No",
                    t.getCreatedAt() == null ? "" : t.getCreatedAt().format(DATE), t.getResolvedAt() == null ? "" : t.getResolvedAt().format(DATE));
        }
        notificationClient.audit("REPORT_EXPORTED", "REPORT", "grievances", format.name());
        return exporter.export(table, format, "grievance-report");
    }

    private long countPendingInvitations(String sellerId) {
        List<Document> result = mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(new Criteria().andOperator(
                                Criteria.where("sellerId").is(sellerId),
                                Criteria.where("status").in(EnumSet.of(ProcEnums.InvitationStatus.INVITED, ProcEnums.InvitationStatus.VIEWED))
                        )),
                        Aggregation.lookup("rfqs", "rfqId", "_id", "rfq"),
                        Aggregation.unwind("rfq"),
                        Aggregation.match(new Criteria().andOperator(
                                Criteria.where("rfq.status").in(RfqStatus.OPEN_FOR_QUOTES),
                                Criteria.where("rfq.submissionDeadline").gt(LocalDateTime.now())
                        )),
                        Aggregation.count().as("total")
                ), RfqInvitation.class, Document.class).getMappedResults();
        return result.isEmpty() ? 0L : ((Number) result.getFirst().get("total")).longValue();
    }

    private long countOpenTickets(String userId) {
        return mongoTemplate.count(Query.query(new Criteria().andOperator(
                new Criteria().orOperator(
                        Criteria.where("sellerId").is(userId),
                        Criteria.where("buyerId").is(userId)
                ),
                Criteria.where("status").in(ProcEnums.TicketStatus.UNRESOLVED)
        )), QueryTicket.class);
    }

    private Map<String, Long> quotationCounts(List<String> rfqIds) {
        if (rfqIds.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> result = new HashMap<>();
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(Criteria.where("rfqId").in(rfqIds)),
                        Aggregation.group("rfqId").count().as("count")
                ), Quotation.class, Document.class).getMappedResults()) {
            result.put(String.valueOf(doc.get("_id")), ((Number) doc.get("count")).longValue());
        }
        return result;
    }

    private List<Document> aggregateByStatus(Class<?> entityClass) {
        return mongoTemplate.aggregate(
                Aggregation.newAggregation(Aggregation.group("status").count().as("count")),
                entityClass, Document.class).getMappedResults();
    }

    private List<Document> aggregateByField(Class<?> entityClass, String field) {
        return mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.group(field).count().as("count"),
                        Aggregation.sort(Sort.by(Sort.Direction.DESC, "count"))
                ), entityClass, Document.class).getMappedResults();
    }

    private static <E extends Enum<E>> Map<String, Long> grouped(List<Document> rows, E[] values) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (E value : values) {
            map.put(value.name(), 0L);
        }
        for (Document row : rows) {
            Object id = row.get("_id");
            if (id != null) {
                map.put(String.valueOf(id), ((Number) row.get("count")).longValue());
            }
        }
        return map;
    }

    private static List<DashboardDtos.CountItem> counts(List<Document> rows) {
        return rows.stream().limit(12)
                .map(row -> new DashboardDtos.CountItem(
                        row.get("_id") == null ? "Unspecified" : String.valueOf(row.get("_id")),
                        ((Number) row.get("count")).longValue()))
                .toList();
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private Map<String, Long> countsByStatus(Class<?> entityClass, String field, String value) {
        Map<String, Long> result = new HashMap<>();
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(Criteria.where(field).is(value)),
                        Aggregation.group("status").count().as("count")
                ), entityClass, Document.class).getMappedResults()) {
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

    private Map<YearMonth, Long> monthlyCount(Class<?> entityClass, String dateField,
                                               Criteria extraMatch, LocalDateTime from) {
        Criteria match = Criteria.where(dateField).gte(from);
        if (extraMatch != null) {
            match = new Criteria().andOperator(match, extraMatch);
        }
        Map<YearMonth, Long> result = new HashMap<>();
        for (Document doc : mongoTemplate.aggregate(
                Aggregation.newAggregation(
                        Aggregation.match(match),
                        Aggregation.project()
                                .and(DateOperators.Year.yearOf(dateField)).as("yr")
                                .and(DateOperators.Month.monthOf(dateField)).as("mo"),
                        Aggregation.group(Fields.fields("yr", "mo")).count().as("count")
                ), entityClass, Document.class).getMappedResults()) {
            Document grp = (Document) doc.get("_id");
            int year = ((Number) grp.get("yr")).intValue();
            int month = ((Number) grp.get("mo")).intValue();
            result.put(YearMonth.of(year, month), ((Number) doc.get("count")).longValue());
        }
        return result;
    }

    private List<DashboardDtos.TrendPoint> buildTrend(Map<YearMonth, Long> monthlyCounts, int months) {
        YearMonth start = YearMonth.now().minusMonths(months - 1L);
        Map<YearMonth, Long> buckets = new LinkedHashMap<>();
        for (int i = 0; i < months; i++) buckets.put(start.plusMonths(i), 0L);
        monthlyCounts.forEach((ym, c) -> { if (buckets.containsKey(ym)) buckets.put(ym, c); });
        return buckets.entrySet().stream()
                .map(e -> new DashboardDtos.TrendPoint(e.getKey().format(MONTH), e.getValue()))
                .toList();
    }

    private static void fillTrend(Map<YearMonth, long[]> trend, Map<YearMonth, Long> counts, int index) {
        counts.forEach((ym, count) -> {
            long[] values = trend.get(ym);
            if (values != null) values[index] = count;
        });
    }
}
