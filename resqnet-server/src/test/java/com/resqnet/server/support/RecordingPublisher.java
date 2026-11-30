package com.resqnet.server.support;

import com.resqnet.common.messaging.DispatchOrder;
import com.resqnet.common.messaging.EventType;
import com.resqnet.common.messaging.LiveEvent;
import com.resqnet.common.messaging.SimulationCommand;
import com.resqnet.server.application.EventPublisher;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory EventPublisher capturing what the application layer would send over JMS. */
public final class RecordingPublisher implements EventPublisher {

    public final List<LiveEvent> events = new CopyOnWriteArrayList<>();
    public final List<DispatchOrder> orders = new CopyOnWriteArrayList<>();
    public final List<SimulationCommand> simulations = new CopyOnWriteArrayList<>();

    @Override
    public void publish(LiveEvent event) {
        events.add(event);
    }

    @Override
    public void sendDispatchOrder(DispatchOrder order) {
        orders.add(order);
    }

    @Override
    public void publishSimulationCommand(SimulationCommand command) {
        simulations.add(command);
    }

    public List<LiveEvent> eventsOfType(EventType type) {
        return events.stream().filter(e -> e.type() == type).toList();
    }

    public List<DispatchOrder> ordersFor(String teamCode) {
        return orders.stream().filter(o -> o.teamCode().equals(teamCode)).toList();
    }

    public void clear() {
        events.clear();
        orders.clear();
        simulations.clear();
    }
}
