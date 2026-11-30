package com.resqnet.console;

import com.resqnet.common.config.Settings;

/** Console configuration (classpath defaults overridable by system properties / environment variables). */
public record ConsoleConfig(String rmiHost, int rmiPort, String jmsUrl, String jmsUser, String jmsPassword,
                            boolean offlineMap) {

    public static ConsoleConfig load() {
        Settings s = Settings.load("resqnet-console");
        return new ConsoleConfig(
                s.get("resqnet.rmi.host", "localhost"),
                s.getInt("resqnet.rmi.registry-port", 1099),
                s.require("resqnet.jms.url"),
                s.get("resqnet.jms.user", "resqnet"),
                s.require("resqnet.jms.password"),
                s.getBoolean("resqnet.map.offline", false));
    }
}
