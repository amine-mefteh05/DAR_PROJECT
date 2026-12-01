package com.resqnet.common.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Version of the RESQNET build. Maven stamps it into {@code version.properties} (resource filtering), so the
 * POM is the single source of truth and no component carries a hard-coded version number.
 */
public final class Version {

    private static final String UNKNOWN = "development build";
    private static final String CURRENT = load();

    private Version() {
    }

    public static String current() {
        return CURRENT;
    }

    private static String load() {
        try (InputStream in = Version.class.getResourceAsStream("/com/resqnet/common/version.properties")) {
            if (in == null) {
                return UNKNOWN;
            }
            Properties properties = new Properties();
            properties.load(in);
            String version = properties.getProperty("version", "").strip();
            return version.isEmpty() || version.startsWith("${") ? UNKNOWN : version;
        } catch (IOException e) {
            return UNKNOWN;
        }
    }
}
