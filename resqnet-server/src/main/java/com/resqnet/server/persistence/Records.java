package com.resqnet.server.persistence;

import com.resqnet.common.model.AssignmentStatus;
import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.IncidentStatus;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.MutualAidStatus;
import com.resqnet.common.model.OperatorRole;
import com.resqnet.common.model.Severity;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;

/** Internal row representations used inside transactions (they carry database ids, never sent to clients). */
public final class Records {

    private Records() {
    }

    public record CenterRecord(int id, String code) {
    }

    public record OperatorRecord(int id, String username, String displayName, OperatorRole role, int centerId,
                                 String passwordHash, boolean active) {
    }

    public record TeamRecord(int id, String code, String name, TeamType type, int centerId, String centerCode,
                             TeamStatus status, LinkStatus link, GeoPoint position, GeoPoint base) {
    }

    public record IncidentRecord(long id, String code, String title, IncidentCategory category, Severity severity,
                                 IncidentStatus status, int centerId, String centerCode, GeoPoint location) {
    }

    public record AssignmentRecord(long id, long incidentId, int teamId, String teamCode, AssignmentStatus status) {
    }

    public record MutualAidRecord(long id, long incidentId, int teamId, int requestingCenterId, int targetCenterId,
                                  MutualAidStatus status) {
    }
}
