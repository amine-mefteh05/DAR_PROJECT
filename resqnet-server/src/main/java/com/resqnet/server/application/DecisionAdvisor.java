package com.resqnet.server.application;

import com.resqnet.common.dto.AllocationAdvice;
import com.resqnet.common.dto.IncidentDto;
import com.resqnet.common.dto.IncidentPriorityDto;
import com.resqnet.common.dto.TeamDto;
import com.resqnet.common.error.ServiceUnavailableException;
import com.resqnet.common.error.ValidationException;
import java.time.Instant;
import java.util.List;

/**
 * Port to the external decision engine. The production implementation is a CORBA client
 * (JacORB) of the Python engine; the application layer does not depend on CORBA types.
 */
public interface DecisionAdvisor {

    AllocationAdvice recommend(IncidentDto incident, List<TeamDto> candidates, int maxResults)
            throws ServiceUnavailableException, ValidationException;

    List<IncidentPriorityDto> prioritize(List<IncidentDto> activeIncidents)
            throws ServiceUnavailableException, ValidationException;

    EngineInfo status() throws ServiceUnavailableException;

    String endpoint();

    record EngineInfo(String name, String version, String runtime, String strategy, Instant startedAt,
                      long decisionsServed) {
    }
}
