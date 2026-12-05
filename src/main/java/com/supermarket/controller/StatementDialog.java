package com.supermarket.controller;

import com.supermarket.model.Customer;
import com.supermarket.model.InvoiceLine;
import com.supermarket.model.Invoice;
import com.supermarket.service.BusinessException;
import com.supermarket.service.DebtService;
import com.supermarket.service.InvoiceService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;

final class StatementDialog {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final DebtService service;
    private final InvoiceService invoiceService;
    private final Customer customer;
    private final Label balance = new Label();
    private final Label carriedIn = new Label();
    private final Label error = new Label();
    private final TableView<DebtService.Movement> table = new TableView<>();
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private List<DebtService.Movement> allMovements = List.of();

    private StatementDialog(DebtService service, InvoiceService invoiceService, Customer customer) {
        this.service = service;
        this.invoiceService = invoiceService;
        this.customer = customer;
    }

    static void show(Node owner, DebtService service, Customer customer) {
        show(owner, service, null, customer);
    }

    static void show(Node owner, DebtService service, InvoiceService invoiceService, Customer customer) {
        new StatementDialog(service, invoiceService, customer).open(owner);
    }

    private void open(Node owner) {
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "",
                new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.setTitle("كشف حساب " + customer.name());

        column("التاريخ", 140, m -> m.dateTime().format(WHEN));
        column("الحركة", 115, DebtService.Movement::type);
        column("التفاصيل", 170, DebtService.Movement::details);
        column("عليه", 75, m -> amount(m.debit()));
        column("دفع", 75, m -> amount(m.credit()));
        column("الرصيد قبل", 90, m -> DbValues.formatPrice(m.before()));
        column("الرصيد بعد", 90, m -> DbValues.formatPrice(m.after()));
        table.setPrefSize(820, 340);
        table.setPlaceholder(new Label("لا توجد حركات"));

        DebtsDialog.dayPicker(from);
        DebtsDialog.dayPicker(to);
        from.setPromptText("من تاريخ");
        to.setPromptText("إلى تاريخ");
        from.valueProperty().addListener((p, o, v) -> filter());
        to.valueProperty().addListener((p, o, v) -> filter());
        Button todayBtn = Ui.button("اليوم", "secondary", () -> { from.setValue(LocalDate.now()); to.setValue(LocalDate.now()); });
        Button allBtn = Ui.button("الكل", "secondary", () -> { from.setValue(null); to.setValue(null); });
        HBox dates = Ui.row(Ui.caption("من"), from, Ui.caption("إلى"), to, todayBtn, allBtn);

        Button correct = new Button("تصحيح دفعة خاطئة");
        correct.getStyleClass().add("danger");
        correct.setDisable(true);

        Button showItems = new Button("عرض أصناف الفاتورة");
        showItems.getStyleClass().add("action");
        showItems.setDisable(true);

        table.getSelectionModel().selectedItemProperty().addListener((property, previous, selected) -> {
            correct.setDisable(selected == null || selected.paymentId() == null || selected.corrected());
            showItems.setDisable(selected == null || selected.invoiceId() == null);
        });
        correct.setOnAction(event -> correct(correct));
        showItems.setOnAction(event -> showInvoiceItems(showItems));

        balance.getStyleClass().add("stats");
        carriedIn.getStyleClass().add("summary-caption");
        error.getStyleClass().addAll("sale-message", "error");
        dialog.getDialogPane().setContent(new VBox(10, balance, dates, carriedIn, table, error,
                Ui.row(correct, showItems)));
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

    private void showInvoiceItems(Node owner) {
        DebtService.Movement selected = table.getSelectionModel().getSelectedItem();
        if (selected == null || selected.invoiceId() == null || invoiceService == null) return;
        try {
            InvoiceService.Details details = invoiceService.details(selected.invoiceId());
            Invoice invoice = details.invoice();
            Alert items = Dialogs.alert(owner, Alert.AlertType.NONE, "",
                    new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
            items.setTitle("أصناف فاتورة رقم " + invoice.invoiceNumber());
            TableView<InvoiceLine> lineTable = Ui.table("لا توجد أصناف");
            Ui.column(lineTable, "المنتج", 220, InvoiceLine::productName);
            Ui.column(lineTable, "الكمية", 100, l -> DbValues.formatQuantity(l.quantity()) + " " + l.unit());
            Ui.column(lineTable, "السعر", 100, l -> DbValues.formatPrice(l.unitPrice()));
            Ui.column(lineTable, "الإجمالي", 100, l -> DbValues.formatPrice(l.lineTotal()));
            lineTable.getItems().setAll(invoice.lines());
            lineTable.setPrefSize(560, 250);
            Label total = new Label("إجمالي الفاتورة: " + DbValues.formatPrice(invoice.total()) + " شيكل");
            total.getStyleClass().add("stats");
            items.getDialogPane().setContent(new VBox(8, total, lineTable));
            items.showAndWait();
        } catch (BusinessException e) {
            error.setText(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            error.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void reload() {
        try {
            allMovements = service.statement(customer.id());
            filter();
            balance.setText(customer.name() + "    الرصيد الحالي: "
                    + DbValues.formatPrice(service.balance(customer.id())) + " شيكل");
        } catch (SQLException e) {
            e.printStackTrace();
            error.setText("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void filter() {
        LocalDate first = from.getValue();
        LocalDate last = to.getValue();
        if (first == null && last == null) {
            table.getItems().setAll(allMovements);
            carriedIn.setText("");
            return;
        }
        BigDecimal carried = BigDecimal.ZERO;
        java.util.List<DebtService.Movement> visible = new java.util.ArrayList<>();
        for (DebtService.Movement m : allMovements) {
            LocalDate day = m.dateTime().toLocalDate();
            boolean before = first != null && day.isBefore(first);
            boolean after = last != null && day.isAfter(last);
            if (before) {
                carried = m.after();
            } else if (!after) {
                visible.add(m);
            }
        }
        table.getItems().setAll(visible);
        if (first != null) {
            carriedIn.setText("الرصيد المُدوَّر عند بداية الفترة: " + DbValues.formatPrice(carried) + " شيكل");
        } else {
            carriedIn.setText("");
        }
    }

    private static String amount(BigDecimal value) {
        return value.signum() == 0 ? "—" : DbValues.formatPrice(value);
    }

    private void column(String title, double width, Function<DebtService.Movement, String> value) {
        TableColumn<DebtService.Movement, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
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
