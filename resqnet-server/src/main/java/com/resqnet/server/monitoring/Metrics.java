package com.resqnet.server.monitoring;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/** Lock-free counters of distributed interactions, exposed on the monitoring page. */
public final class Metrics {

    public final LongAdder rmiCalls = new LongAdder();
    public final LongAdder rmiRejected = new LongAdder();
    public final LongAdder rmiErrors = new LongAdder();
    public final LongAdder jmsPublished = new LongAdder();
    public final LongAdder jmsDispatchOrders = new LongAdder();
    public final LongAdder jmsReportsConsumed = new LongAdder();
    public final LongAdder jmsDropped = new LongAdder();
    public final LongAdder corbaCalls = new LongAdder();
    public final LongAdder corbaFailures = new LongAdder();
    public final LongAdder udpAccepted = new LongAdder();
    public final LongAdder udpRejected = new LongAdder();

    public Map<String, Long> snapshot() {
        Map<String, Long> values = new LinkedHashMap<>();
        values.put("rmi.calls", rmiCalls.sum());
        values.put("rmi.rejected", rmiRejected.sum());
        values.put("rmi.errors", rmiErrors.sum());
        values.put("jms.published", jmsPublished.sum());
        values.put("jms.dispatchOrders", jmsDispatchOrders.sum());
        values.put("jms.reportsConsumed", jmsReportsConsumed.sum());
        values.put("jms.dropped", jmsDropped.sum());
        values.put("corba.calls", corbaCalls.sum());
        values.put("corba.failures", corbaFailures.sum());
        values.put("udp.accepted", udpAccepted.sum());
        values.put("udp.rejected", udpRejected.sum());
        return values;
    }
}
