package com.sidbi.bds.procurement.domain;

import com.sidbi.bds.common.audit.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "feedback_questions")
@Getter
@Setter
public class FeedbackQuestion extends BaseEntity {

    @Id
    private String id;

    private String questionText;

    private ProcEnums.QuestionType questionType;

    private int displayOrder;

    private boolean mandatory;

    private boolean active = true;
}
