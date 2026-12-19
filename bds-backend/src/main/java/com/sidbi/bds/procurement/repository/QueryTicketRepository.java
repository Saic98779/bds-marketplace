package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.QueryTicket;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface QueryTicketRepository extends MongoRepository<QueryTicket, String> {

    long countByTicketTypeAndStatusIn(ProcEnums.TicketType type, Collection<ProcEnums.TicketStatus> statuses);

    long countByEscalatedTrueAndStatusIn(Collection<ProcEnums.TicketStatus> statuses);

    long countByStatusInAndDueAtBefore(Collection<ProcEnums.TicketStatus> statuses, LocalDateTime now);

    List<QueryTicket> findByContextTypeAndContextIdOrderByCreatedAtDesc(ProcEnums.ContextType type, String contextId);
    // countOpenForUser() is implemented via MongoTemplate in QueryService
}
