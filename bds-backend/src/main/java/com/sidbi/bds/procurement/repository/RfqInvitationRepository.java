package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.RfqInvitation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RfqInvitationRepository extends MongoRepository<RfqInvitation, String> {

    Optional<RfqInvitation> findByRfqIdAndSellerId(String rfqId, String sellerId);

    boolean existsByRfqIdAndSellerId(String rfqId, String sellerId);

    List<RfqInvitation> findByRfqIdOrderByInvitedAtAsc(String rfqId);

    long countByRfqId(String rfqId);

    long countBySellerId(String sellerId);

    long countBySellerIdAndStatus(String sellerId, ProcEnums.InvitationStatus status);

    List<RfqInvitation> findByReminderSentFalseAndStatusIn(Collection<ProcEnums.InvitationStatus> statuses);
}
