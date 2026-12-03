package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.PaymentMethod;
import com.supermarket.service.BusinessException;
import com.supermarket.service.DebtService;
import com.supermarket.util.DbValues;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Map;
import java.util.function.Function;

/** Receives a payment from a customer. */
final class CollectDialog {

    /** What the payment is for; a null debt means the total balance. */
    private record Target(Debt debt, String text) {
    }

    private CollectDialog() {
    }

    /** True when a payment was saved. */
    static boolean show(Node owner, DebtService service, Customer customer) throws SQLException {
        BigDecimal balance = service.balance(customer.id());
        if (balance.signum() <= 0) {
            throw new BusinessException("لا يوجد دين على هذا الزبون.");
        }
        ButtonType yes = new ButtonType("حفظ الدفعة", ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("تراجع", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "", yes, no);
        dialog.setTitle("تحصيل من " + customer.name());

        ComboBox<Target> target = new ComboBox<>();
        target.setConverter(converter(Target::text));
        target.setMaxWidth(Double.MAX_VALUE);
        target.getItems().add(new Target(null, "الرصيد العام"));
        Map<Long, BigDecimal> paid = service.paidOn(customer.id());
        for (Debt debt : service.debtsOf(customer.id())) {
            BigDecimal left = debt.amount().subtract(paid.getOrDefault(debt.id(), BigDecimal.ZERO)).min(balance);
            if (debt.invoiceId() != null && left.signum() > 0) {
                target.getItems().add(new Target(debt,
                        debt.description() + " (الباقي " + DbValues.formatPrice(left) + ")"));
            }
        }
        target.getSelectionModel().selectFirst();

        TextField amount = new TextField();
        amount.setPromptText("0.00");
        TextField notes = new TextField();
        ToggleGroup method = new ToggleGroup();
        RadioButton cash = new RadioButton("نقدي");
        RadioButton electronic = new RadioButton("إلكتروني");
        cash.setToggleGroup(method);
        electronic.setToggleGroup(method);
        cash.setSelected(true);
        ComboBox<Account> accounts = new ComboBox<>();
        accounts.setConverter(converter(account -> account.owner() + " - " + account.name()));
        accounts.setPromptText("إلى أي حساب؟");
        accounts.setMaxWidth(Double.MAX_VALUE);
        accounts.getItems().setAll(service.accounts());
        accounts.visibleProperty().bind(electronic.selectedProperty());
        accounts.managedProperty().bind(accounts.visibleProperty());
        accounts.visibleProperty().addListener((property, previous, shown) ->
                dialog.getDialogPane().getScene().getWindow().sizeToScene());
        Label error = new Label();
        error.getStyleClass().addAll("sale-message", "error");
        error.setWrapText(true);

        Label owed = new Label("المطلوب من " + customer.name() + ": " + DbValues.formatPrice(balance) + " شيكل");
        owed.getStyleClass().add("stats");
        VBox form = new VBox(8, owed,
                new Label("الدفعة على"), target,
                new Label("المبلغ (شيكل)"), amount,
                new HBox(16, cash, electronic), accounts,
                new Label("ملاحظات (اختياري)"), notes, error);
        form.setPrefWidth(380);
        dialog.getDialogPane().setContent(form);
        dialog.setOnShown(event -> amount.requestFocus());

        boolean[] done = new boolean[1];
        // A refused payment keeps the pop-up open with the reason.
        dialog.getDialogPane().lookupButton(yes).addEventFilter(ActionEvent.ACTION, event -> {
            try {
                Debt debt = target.getValue().debt();
                Account account = accounts.getValue();
                service.collect(customer.id(), debt == null ? null : debt.id(),
                        new BigDecimal(SalesController.normalizeDigits(amount.getText())),
                        electronic.isSelected() ? PaymentMethod.ELECTRONIC : PaymentMethod.CASH,
                        account == null ? null : account.id(), notes.getText());
                done[0] = true;
            } catch (NumberFormatException e) {
                error.setText("اكتب مبلغ الدفعة.");
                event.consume();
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

    private static <T> StringConverter<T> converter(Function<T, String> text) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : text.apply(value);
            }

            @Override
            public T fromString(String string) {
                return null;
            }
        };
    }
}
