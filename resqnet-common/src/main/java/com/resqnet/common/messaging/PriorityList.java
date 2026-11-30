package com.resqnet.common.messaging;

import com.resqnet.common.dto.IncidentPriorityDto;
import java.util.List;

/** Payload of PRIORITIES_UPDATED: full triage ranking computed by the decision engine. */
public record PriorityList(List<IncidentPriorityDto> items) {

    public PriorityList {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
