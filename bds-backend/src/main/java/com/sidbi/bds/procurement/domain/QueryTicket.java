package com.sidbi.bds.procurement.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "query_tickets")
@CompoundIndex(name = "ix_ticket_context", def = "{'contextType': 1, 'contextId': 1}")
@Getter
@Setter
public class QueryTicket extends BaseEntity {

    @Id
    private String id;

    @Indexed(unique = true, sparse = true)
    private String ticketNumber;

    private ProcEnums.TicketType ticketType;

    private ProcEnums.ContextType contextType;

    private String contextId;

    private String contextReference;

    private String rfqId;

    private String engagementId;

    @Indexed
    private String sellerId;

    private String sellerName;

    @Indexed
    private String buyerId;

    private String buyerName;

    @Indexed
    private String raisedById;

    private String raisedByRole;

    private String raisedByName;

    private String subject;

    private String description;

    private ProcEnums.Priority priority;

    @Indexed
    private ProcEnums.TicketStatus status;

    private boolean escalated;

    private LocalDateTime escalatedAt;

    private String escalationReason;

    private LocalDateTime dueAt;

    private LocalDateTime resolvedAt;

    private String resolutionNote;

    private LocalDateTime closedAt;

    private LocalDateTime lastActivityAt;

    private String lastActorRole;

    private int messageCount;
}
