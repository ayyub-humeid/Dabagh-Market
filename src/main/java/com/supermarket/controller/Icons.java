package com.supermarket.controller;

import javafx.geometry.NodeOrientation;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/** Line icons drawn on a 24x24 grid. Color comes from the ".icon" style in app.css. */
final class Icons {

    static final String HOME = "M3 11 L12 3 L21 11 M5 9.5 V21 H10 V15 H14 V21 H19 V9.5";
    static final String SALES = "M5 3 H19 V21 L16.5 19.5 L14 21 L12 19.5 L10 21 L7.5 19.5 L5 21 Z M8 8 H16 M8 12 H16";
    static final String CUSTOMERS = "M5 8 A4 4 0 1 0 13 8 A4 4 0 1 0 5 8 M2 21 C2 17 5 15 9 15 C13 15 16 17 16 21 "
            + "M16 4.5 C20 5 20 11 16 11.5 M18 15.5 C20.5 16 22 18 22 21";
    static final String PRODUCTS = "M3 7.5 L12 3 L21 7.5 V16.5 L12 21 L3 16.5 Z M3 7.5 L12 12 L21 7.5 M12 12 V21";
    static final String CATEGORIES = "M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z";
    static final String PURCHASES = "M3 4 H5 L7.5 16 H18 L21 8 H6 M8 20 A1 1 0 1 0 10 20 A1 1 0 1 0 8 20 "
            + "M16 20 A1 1 0 1 0 18 20 A1 1 0 1 0 16 20";
    static final String SUPPLIERS = "M2 6 H14 V17 H2 Z M14 10 H18 L22 13.5 V17 H14 "
            + "M5 18 A2 2 0 1 0 9 18 A2 2 0 1 0 5 18 M15 18 A2 2 0 1 0 19 18 A2 2 0 1 0 15 18";
    static final String ACCOUNTS = "M3 6 H19 V9 H21 V20 H3 Z M3 9 H19 M16 14.5 H18";
    static final String EXPENSES = "M2 6 H22 V18 H2 Z M9.5 12 A2.5 2.5 0 1 0 14.5 12 A2.5 2.5 0 1 0 9.5 12 "
            + "M5.5 9.5 V9.6 M18.5 14.5 V14.6";
    static final String REPORTS = "M4 3 V21 H21 M8 17 V12 M13 17 V7 M18 17 V10";
    static final String BACKUP = "M4 6 C4 2 20 2 20 6 C20 10 4 10 4 6 V18 C4 22 20 22 20 18 V6 M4 12 C4 16 20 16 20 12";
    static final String SETTINGS = "M4 7 H13 M19 7 H20 M13 7 A3 3 0 1 0 19 7 A3 3 0 1 0 13 7 "
            + "M4 17 H5 M11 17 H20 M5 17 A3 3 0 1 0 11 17 A3 3 0 1 0 5 17";
    static final String INVOICES = "M9 6 H20 M9 12 H20 M9 18 H20 M4 6 H4.1 M4 12 H4.1 M4 18 H4.1";
    static final String PLUS = "M12 5 V19 M5 12 H19";
    static final String MINUS = "M5 12 H19";
    static final String CLOSE = "M6 6 L18 18 M18 6 L6 18";
    static final String MENU = "M4 6 H20 M4 12 H20 M4 18 H20";
    static final String SUN = "M8 12 A4 4 0 1 0 16 12 A4 4 0 1 0 8 12 M12 2 V4 M12 20 V22 M2 12 H4 M20 12 H22 "
            + "M5 5 L6.5 6.5 M17.5 17.5 L19 19 M5 19 L6.5 17.5 M17.5 6.5 L19 5";
    static final String MOON = "M20 14.5 C13 17 7 11 9.5 4 C2 6 2 20 12 20.5 C16 20.5 19 18 20 14.5 Z";

    private Icons() {
    }

    static StackPane of(String path) {
        SVGPath shape = new SVGPath();
        shape.setContent(path);
        shape.getStyleClass().add("icon");
        shape.setStrokeLineCap(StrokeLineCap.ROUND);
        shape.setStrokeLineJoin(StrokeLineJoin.ROUND);
        shape.setScaleX(0.8);
        shape.setScaleY(0.8);
        StackPane box = new StackPane(shape);
        box.setMinSize(20, 20);
        box.setPrefSize(20, 20);
        box.setMaxSize(20, 20);
        // Icons are pictures: do not mirror them in the right-to-left layout.
        box.setNodeOrientation(NodeOrientation.LEFT_TO_RIGHT);
        return box;
    }
}
