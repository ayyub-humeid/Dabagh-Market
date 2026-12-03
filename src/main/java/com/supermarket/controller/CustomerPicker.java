package com.supermarket.controller;

import com.supermarket.model.Customer;
import com.supermarket.service.BusinessException;
import com.supermarket.service.SaleService;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.Optional;

/** Choose the customer of a credit sale, or add a new one without leaving the invoice. */
final class CustomerPicker {

    private final SaleService service;
    private final TextField search = new TextField();
    private final ListView<Customer> list = new ListView<>();
    private final TextField name = new TextField();
    private final TextField phone = new TextField();
    private final Label error = new Label();

    private CustomerPicker(SaleService service) {
        this.service = service;
    }

    static Optional<Customer> choose(Node owner, SaleService service) {
        return new CustomerPicker(service).show(owner);
    }

    static String describe(Customer customer) {
        return customer.phone() == null ? customer.name() : customer.name() + " - " + customer.phone();
    }

    private Optional<Customer> show(Node owner) {
        ButtonType pick = new ButtonType("اختيار", ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType("إلغاء", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "", pick, cancel);

        search.setPromptText("بحث بالاسم أو الهاتف");
        name.setPromptText("اسم الزبون الجديد");
        phone.setPromptText("الهاتف (اختياري)");
        list.setPrefHeight(220);
        list.setPlaceholder(new Label("لا يوجد زبون مطابق"));
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Customer customer, boolean empty) {
                super.updateItem(customer, empty);
                setText(empty || customer == null ? null : describe(customer));
            }
        });
        error.getStyleClass().addAll("sale-message", "error");

        Button add = new Button("إضافة واختيار");
        add.getStyleClass().add("secondary");
        HBox.setHgrow(name, Priority.ALWAYS);
        VBox form = new VBox(8, search, list, new Label("زبون جديد"), new HBox(8, name, phone), add, error);
        form.setPrefWidth(420);
        dialog.getDialogPane().setContent(form);

        Button pickButton = (Button) dialog.getDialogPane().lookupButton(pick);
        pickButton.disableProperty().bind(list.getSelectionModel().selectedItemProperty().isNull());

        Customer[] added = new Customer[1];
        add.setOnAction(event -> {
            try {
                added[0] = service.addCustomer(name.getText(), phone.getText());
                dialog.setResult(pick);
                dialog.close();
            } catch (BusinessException e) {
                error.setText(e.getMessage());
            } catch (SQLException e) {
                databaseError(e);
            }
        });
        // Enter in the new-customer boxes adds; it must not press "choose".
        for (TextField field : new TextField[]{name, phone}) {
            field.addEventFilter(ActionEvent.ACTION, event -> {
                add.fire();
                event.consume();
            });
        }

        search.textProperty().addListener((property, previous, text) -> find(text));
        list.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && !pickButton.isDisabled()) {
                pickButton.fire();
            }
        });
        find("");
        dialog.setOnShown(event -> search.requestFocus());

        return dialog.showAndWait().filter(pick::equals)
                .map(button -> added[0] != null ? added[0] : list.getSelectionModel().getSelectedItem());
    }

    private void find(String text) {
        try {
            list.getItems().setAll(service.searchCustomers(text));
            list.getSelectionModel().selectFirst();
        } catch (SQLException e) {
            databaseError(e);
        }
    }

    private void databaseError(SQLException e) {
        e.printStackTrace();
        error.setText("تعذر الوصول إلى قاعدة البيانات.");
    }
}
