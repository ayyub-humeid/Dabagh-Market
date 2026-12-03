package com.supermarket.controller;

import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;

/** Alerts that follow the window's theme and right-to-left direction. */
final class Dialogs {

    private Dialogs() {
    }

    static void error(Node owner, String message) {
        alert(owner, Alert.AlertType.ERROR, message,
                new ButtonType("حسناً", ButtonBar.ButtonData.OK_DONE)).showAndWait();
    }

    static boolean confirm(Node owner, String message, String actionText) {
        ButtonType action = new ButtonType(actionText, ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("إلغاء", ButtonBar.ButtonData.CANCEL_CLOSE);
        return alert(owner, Alert.AlertType.CONFIRMATION, message, action, cancel)
                .showAndWait().filter(action::equals).isPresent();
    }

    private static Alert alert(Node owner, Alert.AlertType type, String message, ButtonType... buttons) {
        Alert alert = new Alert(type, message, buttons);
        alert.initOwner(owner.getScene().getWindow());
        alert.setTitle("السوبرماركت");
        alert.setHeaderText(null);
        DialogPane pane = alert.getDialogPane();
        pane.getStylesheets().setAll(owner.getScene().getStylesheets());
        pane.setNodeOrientation(owner.getScene().getNodeOrientation());
        return alert;
    }
}
