package com.resqnet.console;

import javafx.application.Application;

/**
 * Entry point. A launcher class that does not extend {@link Application} lets the console run from a plain
 * classpath (shaded jar) without the JavaFX module-path checks.
 */
public final class ConsoleLauncher {

    private ConsoleLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(ConsoleApp.class, args);
    }
}
