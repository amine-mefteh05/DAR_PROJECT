package com.resqnet.server.application;

import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.SimulationCommand;

/** Outbound messaging port of the application layer (implemented over JMS by JmsGateway). */
public interface EventPublisher {

    /** Broadcasts a live event on its topic (asynchronous, never blocks the caller). */
    void publish(LiveEvent event);

    /** Sends an order to one field unit through the dispatch queue. */
    void sendDispatchOrder(DispatchOrder order);

    /** SIMULATION ONLY: instruction for the field-unit simulator. */
    void publishSimulationCommand(SimulationCommand command);
}
