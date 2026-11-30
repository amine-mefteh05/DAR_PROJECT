package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.Severity;
import java.io.Serializable;

/** Emergency report submitted by an operator. Validated by the server (see IncidentValidator). */
public record NewIncidentRequest(String title, IncidentCategory category, Severity severity, String description,
                                 String address, GeoPoint location, int estimatedVictims) implements Serializable {
}
