package com.sidbi.bds.procurement.repository;

import com.sidbi.bds.procurement.domain.FeedbackQuestion;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface FeedbackQuestionRepository extends MongoRepository<FeedbackQuestion, String> {

    List<FeedbackQuestion> findByActiveTrueOrderByDisplayOrderAsc();

    List<FeedbackQuestion> findAllByOrderByDisplayOrderAsc();
}
