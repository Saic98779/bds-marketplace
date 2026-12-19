package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.ProcEnums;
import com.sidbi.bds.procurement.domain.ProcurementDocument;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ProcurementDocumentRepository extends MongoRepository<ProcurementDocument, String> {

    List<ProcurementDocument> findByOwnerTypeAndOwnerIdOrderByCreatedAtAsc(ProcEnums.OwnerType ownerType, String ownerId);

    long countByOwnerTypeAndOwnerId(ProcEnums.OwnerType ownerType, String ownerId);

    Optional<ProcurementDocument> findByIdAndOwnerTypeAndOwnerId(String id, ProcEnums.OwnerType ownerType, String ownerId);
}
