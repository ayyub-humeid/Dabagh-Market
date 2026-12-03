package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.PaymentMethod;
import com.supermarket.model.PaymentStatus;
import com.supermarket.model.RecordStatus;
import com.supermarket.service.BusinessException;
import com.supermarket.service.SaleService;
import com.supermarket.util.DbValues;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;

/** Says what cancelling or deleting will do, asks how the refund is paid, then does it. */
final class CloseInvoiceDialog {

    private CloseInvoiceDialog() {
    }

    /** True when the invoice was cancelled or deleted. */
    static boolean confirm(Node owner, SaleService service, SaleService.Editable invoice, RecordStatus status,
                           String verb) throws SQLException {
        ButtonType yes = new ButtonType(verb + " الفاتورة", ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("تراجع", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "", yes, no);

        VBox form = new VBox(8,
                new Label(verb + " الفاتورة رقم " + invoice.invoice().invoiceNumber() + "؟"),
                new Label("ترجع المنتجات إلى المخزون."));
        form.setPrefWidth(380);
        if (invoice.invoice().remaining().signum() > 0) {
            form.getChildren().add(new Label("يُزال الدين: "
                    + DbValues.formatPrice(invoice.invoice().remaining()) + " شيكل"));
        }

        ToggleGroup method = new ToggleGroup();
        RadioButton cash = new RadioButton("نقدي");
        RadioButton electronic = new RadioButton("إلكتروني");
        cash.setToggleGroup(method);
        electronic.setToggleGroup(method);
        cash.setSelected(true);
        ComboBox<Account> accounts = new ComboBox<>();
        accounts.setPromptText("من أي حساب؟");
        accounts.setMaxWidth(Double.MAX_VALUE);
        accounts.getItems().setAll(service.accounts());
        accounts.setConverter(new StringConverter<>() {
            @Override
            public String toString(Account account) {
                return account == null ? "" : account.owner() + " - " + account.name();
            }

            @Override
            public Account fromString(String text) {
                return null;
            }
        });
        accounts.visibleProperty().bind(electronic.selectedProperty());
        accounts.managedProperty().bind(accounts.visibleProperty());
        // Start from the account the money came into, if there was one.
        invoice.invoice().payments().stream()
                .filter(p -> p.status() == PaymentStatus.ACTIVE && p.accountId() != null)
                .findFirst()
                .flatMap(p -> accounts.getItems().stream().filter(a -> a.id() == p.accountId()).findFirst())
                .ifPresent(accounts::setValue);

        // What was received on the invoice, plus debt payments that no other debt can absorb.
        BigDecimal back = invoice.held().add(service.excessAfter(invoice.invoice().id(),
                invoice.invoice().customerId(), BigDecimal.ZERO));
        if (back.signum() > 0) {
            form.getChildren().addAll(
                    new Label("يرجع للزبون: " + DbValues.formatPrice(back) + " شيكل. طريقة الإرجاع:"),
                    new HBox(16, cash, electronic), accounts);
        }
        Label error = new Label();
        error.getStyleClass().addAll("sale-message", "error");
        form.getChildren().add(error);
        dialog.getDialogPane().setContent(form);

        boolean[] done = new boolean[1];
        // A refused request keeps the pop-up open with the reason.
        dialog.getDialogPane().lookupButton(yes).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                Account account = accounts.getValue();
                service.close(invoice.invoice().id(), status,
                        electronic.isSelected() ? PaymentMethod.ELECTRONIC : PaymentMethod.CASH,
                        account == null ? null : account.id());
                done[0] = true;
            } catch (BusinessException e) {
                error.setText(e.getMessage());
                event.consume();
            } catch (SQLException e) {
                e.printStackTrace();
                error.setText("تعذر الوصول إلى قاعدة البيانات.");
                event.consume();
            }
        });
        dialog.showAndWait();
        return done[0];
    }
}
