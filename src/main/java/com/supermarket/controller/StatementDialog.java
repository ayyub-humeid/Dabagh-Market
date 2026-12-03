package com.supermarket.controller;

import com.supermarket.model.Customer;
import com.supermarket.service.BusinessException;
import com.supermarket.service.DebtService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

/** A customer's statement: every movement with the balance before and after it. */
final class StatementDialog {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final DebtService service;
    private final Customer customer;
    private final Label balance = new Label();
    private final Label error = new Label();
    private final TableView<DebtService.Movement> table = new TableView<>();

    private StatementDialog(DebtService service, Customer customer) {
        this.service = service;
        this.customer = customer;
    }

    static void show(Node owner, DebtService service, Customer customer) {
        new StatementDialog(service, customer).open(owner);
    }

    private void open(Node owner) {
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "",
                new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.setTitle("كشف حساب " + customer.name());

        column("التاريخ", 160, m -> m.dateTime().format(WHEN));
        column("الحركة", 115, DebtService.Movement::type);
        column("التفاصيل", 190, DebtService.Movement::details);
        column("عليه", 75, m -> amount(m.debit()));
        column("دفع", 75, m -> amount(m.credit()));
        column("الرصيد قبل", 90, m -> DbValues.formatPrice(m.before()));
        column("الرصيد بعد", 90, m -> DbValues.formatPrice(m.after()));
        table.setPrefSize(820, 340);
        table.setPlaceholder(new Label("لا توجد حركات"));

        Button correct = new Button("تصحيح دفعة خاطئة");
        correct.getStyleClass().add("danger");
        correct.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((property, previous, selected) ->
                correct.setDisable(selected == null || selected.paymentId() == null || selected.corrected()));
        correct.setOnAction(event -> correct(correct));

        balance.getStyleClass().add("stats");
        error.getStyleClass().addAll("sale-message", "error");
        dialog.getDialogPane().setContent(new VBox(10, balance, table, error, correct));
        reload();
        dialog.showAndWait();
    }

    private void correct(Node owner) {
        DebtService.Movement selected = table.getSelectionModel().getSelectedItem();
        if (!Dialogs.confirm(owner, "للدفعة المسجلة بالخطأ فقط، أي لم يُقبض مالها. يرجع المبلغ "
                + DbValues.formatPrice(selected.credit()) + " شيكل ديناً على الزبون. متابعة؟", "تصحيح")) {
            return;
        }
        try {
            service.correctPayment(selected.paymentId());
            reload();
        } catch (BusinessException e) {
            error.setText(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            error.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void reload() {
        try {
            List<DebtService.Movement> movements = service.statement(customer.id());
            table.getItems().setAll(movements);
            balance.setText(customer.name() + "    الرصيد الحالي: "
                    + DbValues.formatPrice(service.balance(customer.id())) + " شيكل");
        } catch (SQLException e) {
            e.printStackTrace();
            error.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private static String amount(BigDecimal value) {
        return value.signum() == 0 ? "—" : DbValues.formatPrice(value);
    }

    private void column(String title, double width, Function<DebtService.Movement, String> value) {
        TableColumn<DebtService.Movement, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false); // the running balance only reads in date order
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        if (title.equals("التفاصيل")) {
            column.setCellFactory(c -> new javafx.scene.control.TableCell<>() {
                @Override
                protected void updateItem(String text, boolean empty) {
                    super.updateItem(text, empty);
                    setText(empty ? null : text);
                    setTooltip(empty || text.isEmpty() ? null : new Tooltip(text));
                }
            });
        }
        table.getColumns().add(column);
    }
}
