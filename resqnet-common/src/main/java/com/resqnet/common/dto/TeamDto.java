package com.resqnet.common.dto;

import com.resqnet.common.model.GeoPoint;
import com.resqnet.common.model.LinkStatus;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/** Snapshot of a rescue team, including its current mission (if any) and its link status. */
public record TeamDto(
        int id,
        String code,
        String name,
        TeamType type,
        String centerCode,
        TeamStatus status,
        int crewSize,
        GeoPoint base,
        GeoPoint position,
        LinkStatus link,
        Instant lastHeartbeatAt,
        Long activeAssignmentId,
        String activeIncidentCode,
        GeoPoint activeIncidentLocation,
        int missionsLast24h,
        Instant updatedAt,
        long version) implements Serializable {

    public TeamDto {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(position, "position");
        link = link == null ? LinkStatus.UNKNOWN : link;
    }

    public TeamDto withLink(LinkStatus newLink, Instant heartbeatAt) {
        return new TeamDto(id, code, name, type, centerCode, status, crewSize, base, position, newLink,
                heartbeatAt, activeAssignmentId, activeIncidentCode, activeIncidentLocation, missionsLast24h,
                updatedAt, version);
    }

    public TeamDto withPosition(GeoPoint newPosition, Instant heartbeatAt) {
        return new TeamDto(id, code, name, type, centerCode, status, crewSize, base, newPosition, link,
                heartbeatAt, activeAssignmentId, activeIncidentCode, activeIncidentLocation, missionsLast24h,
                updatedAt, version);
    }
}
