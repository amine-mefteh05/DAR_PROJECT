package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.TeamType;
import java.io.Serializable;

/** Registration of a new rescue team (supervisors only). */
public record NewTeamRequest(String code, String name, TeamType type, int crewSize, GeoPoint base, String centerCode)
        implements Serializable {
}
