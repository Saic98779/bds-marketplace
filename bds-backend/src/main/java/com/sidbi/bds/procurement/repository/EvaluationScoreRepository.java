package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.EvaluationScore;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface EvaluationScoreRepository extends MongoRepository<EvaluationScore, String> {

    List<EvaluationScore> findByRfqId(String rfqId);

    void deleteByRfqId(String rfqId);
}
