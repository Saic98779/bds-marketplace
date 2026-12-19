package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.EvaluationCriterion;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface EvaluationCriterionRepository extends MongoRepository<EvaluationCriterion, String> {

    List<EvaluationCriterion> findByRfqIdOrderByDisplayOrderAsc(String rfqId);

    void deleteByRfqId(String rfqId);
}
