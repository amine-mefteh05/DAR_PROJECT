package com.resqnet.server;

import com.resqnet.common.config.Settings;
import com.resqnet.common.dto.ServerInfo;
import com.resqnet.common.jndi.JndiSupport;
import com.resqnet.common.rmi.AuthService;
import com.resqnet.common.rmi.ServiceNames;
import javax.naming.Context;

/** Docker health check: performs a real RMI call through JNDI against the local server. */
public final class HealthCheck {

    private HealthCheck() {
    }

    public static void main(String[] args) {
        int port = Settings.load("resqnet-server").getInt("resqnet.rmi.registry-port", 1099);
        try {
            Context context = JndiSupport.rmiRegistry("localhost", port);
            AuthService auth = JndiSupport.lookup(context, ServiceNames.AUTH, AuthService.class);
            ServerInfo info = auth.serverInfo();
            System.out.println("OK " + info.product() + " " + info.version());
            System.exit(0);
        } catch (Exception e) {
            System.out.println("UNHEALTHY " + e);
            System.exit(1);
        }
    }
}
