package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.QueryMessage;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface QueryMessageRepository extends MongoRepository<QueryMessage, String> {

    List<QueryMessage> findByTicketIdOrderByCreatedAtAsc(String ticketId);
}
