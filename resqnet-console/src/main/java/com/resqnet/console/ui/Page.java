package com.resqnet.console.ui;

import javafx.scene.Node;
import org.kordamp.ikonli.Ikon;

/** A top-level page of the console. The view is built lazily, once. */
public abstract class Page {

    protected final AppContext ctx;
    private Node view;

    protected Page(AppContext ctx) {
        this.ctx = ctx;
    }

    public abstract String id();

    public abstract String title();

    public abstract String subtitle();

    public abstract Ikon icon();

    protected abstract Node build();

    public final Node view() {
        if (view == null) {
            view = build();
        }
        return view;
    }

    /** Called each time the page becomes visible; {@code argument} may select an item. */
    public void onShow(Object argument) {
    }

    public void onHide() {
    }
}
