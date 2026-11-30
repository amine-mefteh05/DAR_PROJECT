package com.resqnet.server.application;

import com.resqnet.common.dto.AgentLinkDto;
import com.resqnet.common.dto.TelemetryStats;
import java.util.List;

/** Read side of the UDP heartbeat monitor. */
public interface LinkMonitor {

    List<AgentLinkDto> links();

    TelemetryStats stats();
}
