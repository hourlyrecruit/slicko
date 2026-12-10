package com.slicko.order.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record DecisionRequest(

    @NotNull(message = "Decision is required")
    Decision decision,

    @Size(max = 500, message = "Decision note cannot exceed 500 characters")
    String decisionNote

) {
    public enum Decision {
        APPROVE,
        REJECT
    }
}
