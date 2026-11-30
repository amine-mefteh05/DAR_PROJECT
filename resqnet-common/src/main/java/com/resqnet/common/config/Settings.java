package com.resqnet.common.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Centralised, layered configuration. A key such as {@code resqnet.rmi.port} is resolved from, in order:
 * <ol>
 *   <li>the JVM system property {@code -Dresqnet.rmi.port=...}</li>
 *   <li>the environment variable {@code RESQNET_RMI_PORT} (Docker-friendly)</li>
 *   <li>an optional properties file given by {@code -Dresqnet.config=path}</li>
 *   <li>the application defaults bundled on the classpath ({@code /<app>.properties})</li>
 *   <li>the default passed by the caller</li>
 * </ol>
 * No secret or host name is hard-coded in the source code.
 */
public final class Settings {

    private final Properties layered;
    private final Map<String, String> environment;

    private Settings(Properties layered, Map<String, String> environment) {
        this.layered = layered;
        this.environment = environment;
    }

    /** Loads classpath defaults {@code /<application>.properties} and the optional external file. */
    public static Settings load(String application) {
        Properties props = new Properties();
        try (InputStream in = Settings.class.getResourceAsStream("/" + application + ".properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read classpath defaults for " + application, e);
        }
        String external = System.getProperty("resqnet.config");
        if (external != null && !external.isBlank()) {
            try (InputStream in = Files.newInputStream(Path.of(external))) {
                props.load(in);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot read configuration file " + external, e);
            }
        }
        return new Settings(props, System.getenv());
    }

    /** For tests: explicit values only. */
    public static Settings of(Map<String, String> values) {
        Properties props = new Properties();
        props.putAll(values);
        return new Settings(props, Map.of());
    }

    public static String environmentName(String key) {
        return key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_');
    }

    public String get(String key, String defaultValue) {
        String value = System.getProperty(key);
        if (value == null) {
            value = environment.get(environmentName(key));
        }
        if (value == null) {
            value = layered.getProperty(key);
        }
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    public String require(String key) {
        String value = get(key, null);
        if (value == null) {
            throw new IllegalStateException("Missing required configuration '" + key
                    + "' (system property or environment variable " + environmentName(key) + ")");
        }
        return value;
    }

    public int getInt(String key, int defaultValue) {
        String value = get(key, null);
        try {
            return value == null ? defaultValue : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Configuration '" + key + "' must be an integer: " + value, e);
        }
    }

    public double getDouble(String key, double defaultValue) {
        String value = get(key, null);
        try {
            return value == null ? defaultValue : Double.parseDouble(value);
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Configuration '" + key + "' must be a number: " + value, e);
        }
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String value = get(key, null);
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    /** Durations are expressed in seconds or with an ISO-8601 value (PT5S). */
    public Duration getDuration(String key, Duration defaultValue) {
        String value = get(key, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return value.startsWith("P") || value.startsWith("p")
                    ? Duration.parse(value)
                    : Duration.ofMillis(Math.round(Double.parseDouble(value) * 1000));
        } catch (RuntimeException e) {
            throw new IllegalStateException("Configuration '" + key + "' must be a duration: " + value, e);
        }
    }

    @Override
    public String toString() {
        return "Settings" + Objects.toString(layered.stringPropertyNames());
    }
}
