package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.QuotationVersion;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface QuotationVersionRepository extends MongoRepository<QuotationVersion, String> {

    List<QuotationVersion> findByQuotationIdOrderByVersionNoDesc(String quotationId);
}
