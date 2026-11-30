package com.resqnet.console.ui;

import com.resqnet.common.model.EventLevel;
import javafx.scene.Node;

/** Services offered by the application shell to the pages. */
public interface Shell {

    /** Navigates to a page; {@code argument} lets a page focus an item (e.g. an incident code). */
    void navigate(String pageId, Object argument);

    default void navigate(String pageId) {
        navigate(pageId, null);
    }

    void toast(EventLevel level, String title, String message);

    default void success(String message) {
        toast(EventLevel.INFO, "Done", message);
    }

    default void error(String message) {
        toast(EventLevel.CRITICAL, "Operation failed", message);
    }

    /** Shows a modal dialog over the application. */
    void showDialog(Node content);

    void closeDialog();
}
