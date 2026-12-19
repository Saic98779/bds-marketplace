package com.sidbi.bds.procurement.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FeedbackAnswer {

    private String questionId;

    private String questionText;

    private ProcEnums.QuestionType questionType;

    private Integer ratingValue;

    private Boolean booleanValue;

    private String textValue;
}
