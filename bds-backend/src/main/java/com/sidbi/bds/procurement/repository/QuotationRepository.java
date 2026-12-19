package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.Quotation;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuotationRepository extends MongoRepository<Quotation, String> {

    /** A provider may submit several quotations for one RFQ; this returns the most recent. */
    Optional<Quotation> findFirstByRfqIdAndSellerIdOrderByIdDesc(String rfqId, String sellerId);

    List<Quotation> findByRfqIdAndStatusInOrderByTotalAmountAsc(String rfqId, Collection<ProcEnums.QuotationStatus> statuses);

    List<Quotation> findByRfqIdAndStatusIn(String rfqId, Collection<ProcEnums.QuotationStatus> statuses);

    long countByRfqIdAndStatusIn(String rfqId, Collection<ProcEnums.QuotationStatus> statuses);

    long countBySellerIdAndStatusIn(String sellerId, Collection<ProcEnums.QuotationStatus> statuses);

    long countByBuyerIdAndStatusIn(String buyerId, Collection<ProcEnums.QuotationStatus> statuses);

    List<Quotation> findByStatusInAndValidUntilBefore(Collection<ProcEnums.QuotationStatus> statuses, LocalDate date);

    List<Quotation> findTop5BySellerIdOrderByUpdatedAtDesc(String sellerId);
    // Aggregate queries are via MongoTemplate in QuotationService
}
