package com.resqnet.common.dto;

import java.io.Serializable;

/** Operational picture of one coordination center, computed from live data. */
public record CenterSnapshot(CenterDto center, int activeIncidents, int criticalIncidents, int teamsTotal,
                             int teamsAvailable, int teamsEngaged, int teamsOffline, int operatorsOnline,
                             int mutualAidPendingIn, int mutualAidPendingOut) implements Serializable {
}
