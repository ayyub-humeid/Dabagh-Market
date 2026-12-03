package com.supermarket.controller;

import com.supermarket.model.Account;
import com.supermarket.model.Customer;
import com.supermarket.model.Debt;
import com.supermarket.model.PaymentMethod;
import com.supermarket.service.BusinessException;
import com.supermarket.service.DebtService;
import com.supermarket.util.DbValues;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** One customer's debts: add a new one, or correct and delete those typed in by hand. */
final class DebtsDialog {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    @FunctionalInterface
    private interface Action {
        void run() throws SQLException;
    }

    private final DebtService service;
    private final Customer customer;
    private final Label balance = new Label();
    private final TableView<Debt> table = new TableView<>();
    private final TextField amount = new TextField();
    private final TextField description = new TextField();
    private final DatePicker date = new DatePicker();
    private final DatePicker from = new DatePicker();
    private final DatePicker to = new DatePicker();
    private final Button save = new Button();
    private final Button cancel = new Button("إلغاء التعديل");
    private final Label message = new Label();
    private final Label formTitle = new Label();
    private Debt editing;
    private Map<Long, BigDecimal> paid = Map.of();

    private DebtsDialog(DebtService service, Customer customer) {
        this.service = service;
        this.customer = customer;
    }

    static void show(Node owner, DebtService service, Customer customer) {
        new DebtsDialog(service, customer).open(owner);
    }

    private void open(Node owner) {
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "",
                new ButtonType("إغلاق", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.setTitle("ديون " + customer.name());

        column("التاريخ", 120, debt -> debt.dateTime().format(DAY));
        column("المبلغ", 100, debt -> DbValues.formatPrice(debt.amount()));
        column("البيان", 160, debt -> debt.description() == null ? "—" : debt.description());
        column("المسدد منه", 100, debt -> paid.containsKey(debt.id())
                ? DbValues.formatPrice(paid.get(debt.id())) : "—");
        column("المصدر", 100, debt -> debt.invoiceId() == null ? "دين مباشر" : "فاتورة");
        table.setPrefHeight(180);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        amount.setPromptText("0.00");
        amount.setPrefWidth(110);
        description.setPromptText("مثال: رصيد قديم");
        dayPicker(date);
        dayPicker(from);
        dayPicker(to);
        from.setPromptText("من تاريخ");
        to.setPromptText("إلى تاريخ");
        from.setPrefWidth(135);
        to.setPrefWidth(135);
        from.valueProperty().addListener((property, previous, value) -> run(this::reload));
        to.valueProperty().addListener((property, previous, value) -> run(this::reload));
        Button today = new Button("اليوم");
        today.getStyleClass().add("secondary");
        today.setOnAction(event -> filter(LocalDate.now()));
        Button all = new Button("الكل");
        all.getStyleClass().add("secondary");
        all.setOnAction(event -> filter(null));
        amount.setOnAction(event -> save());
        description.setOnAction(event -> save());
        save.setOnAction(event -> save());
        cancel.getStyleClass().add("secondary");
        cancel.setOnAction(event -> clearForm());

        Button edit = new Button("تعديل");
        edit.getStyleClass().add("secondary");
        edit.setOnAction(event -> edit());
        Button delete = new Button("حذف");
        delete.getStyleClass().add("danger");
        delete.setOnAction(event -> delete(delete));
        var nothing = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(nothing);
        delete.disableProperty().bind(nothing);

        balance.getStyleClass().add("page-title");
        message.getStyleClass().add("sale-message");
        // Two labelled blocks: entering a new debt, then looking through the existing ones.
        GridPane fields = new GridPane();
        fields.setHgap(8);
        fields.setVgap(4);
        fields.addRow(0, new Label("المبلغ (شيكل)"), new Label("البيان (اختياري)"), new Label("التاريخ"));
        fields.addRow(1, amount, description, date);
        GridPane.setHgrow(description, Priority.ALWAYS);
        formTitle.getStyleClass().add("label-bold");
        HBox actions = new HBox(8, save, cancel, message);
        actions.setAlignment(Pos.CENTER_LEFT);
        VBox entry = new VBox(10, formTitle, fields, actions);
        entry.getStyleClass().add("form-box");

        HBox dates = new HBox(8, new Label("من"), from, new Label("إلى"), to, today, all);
        dates.setAlignment(Pos.CENTER_LEFT);
        Button collect = new Button("تحصيل دفعة");
        collect.setOnAction(event -> run(() -> {
            if (CollectDialog.show(collect, service, customer)) {
                done("تم تسجيل الدفعة");
            }
        }));
        Button statement = new Button("كشف الحساب");
        statement.getStyleClass().add("secondary");
        statement.setOnAction(event -> {
            StatementDialog.show(statement, service, customer);
            // A payment may have been corrected there.
            run(this::reload);
        });
        // The buttons get their own line, so a long name or balance cannot squeeze them.
        collect.setMinWidth(Region.USE_PREF_SIZE);
        statement.setMinWidth(Region.USE_PREF_SIZE);
        VBox header = new VBox(8, balance, new HBox(8, collect, statement));
        VBox form = new VBox(12, header, entry, dates, table, new HBox(8, edit, delete));
        form.setPrefWidth(580);
        dialog.getDialogPane().setContent(form);
        dialog.setOnShown(event -> amount.requestFocus());

        clearForm();
        run(this::reload);
        dialog.showAndWait();
    }

    private void save() {
        run(() -> {
            BigDecimal value = typedAmount();
            if (editing == null) {
                service.add(customer.id(), value, date.getValue(), description.getText());
                done("أضيف دين بمبلغ " + DbValues.formatPrice(value) + " شيكل");
                return;
            }
            BigDecimal back = service.refundNeeded(editing.id(), value);
            DebtService.RefundBy refundBy = null;
            if (back.signum() > 0) {
                Optional<DebtService.RefundBy> chosen = askRefund(save, service.accounts(), back);
                if (chosen.isEmpty()) {
                    return;
                }
                refundBy = chosen.get();
            }
            service.edit(editing.id(), value, date.getValue(), description.getText(), refundBy);
            done("تم حفظ التعديل");
        });
        amount.requestFocus();
    }

    private void edit() {
        Debt selected = table.getSelectionModel().getSelectedItem();
        if (selected.invoiceId() != null) {
            fail("هذا دين فاتورة. عدّله من صفحة الفواتير.");
            return;
        }
        editing = selected;
        amount.setText(DbValues.formatPrice(selected.amount()));
        description.setText(selected.description() == null ? "" : selected.description());
        date.setValue(selected.dateTime().toLocalDate());
        save.setText("حفظ التعديل");
        formTitle.setText("تعديل دين");
        cancel.setVisible(true);
        amount.requestFocus();
    }

    private void delete(Node owner) {
        Debt selected = table.getSelectionModel().getSelectedItem();
        run(() -> {
            BigDecimal back = service.refundNeeded(selected.id(), BigDecimal.ZERO);
            DebtService.RefundBy refundBy = null;
            if (back.signum() > 0) {
                Optional<DebtService.RefundBy> chosen = askRefund(owner, service.accounts(), back);
                if (chosen.isEmpty()) {
                    return;
                }
                refundBy = chosen.get();
            } else if (!Dialogs.confirm(owner,
                    "حذف الدين " + DbValues.formatPrice(selected.amount()) + " شيكل؟", "حذف")) {
                return;
            }
            service.delete(selected.id(), refundBy);
            done("تم حذف الدين");
        });
    }

    static Optional<DebtService.RefundBy> askRefund(Node owner, List<Account> choices, BigDecimal back) {
        ButtonType yes = new ButtonType("حفظ", ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("تراجع", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert dialog = Dialogs.alert(owner, Alert.AlertType.NONE, "", yes, no);
        ToggleGroup method = new ToggleGroup();
        RadioButton cash = new RadioButton("نقدي");
        RadioButton electronic = new RadioButton("إلكتروني");
        cash.setToggleGroup(method);
        electronic.setToggleGroup(method);
        cash.setSelected(true);
        ComboBox<Account> accounts = new ComboBox<>();
        accounts.setPromptText("من أي حساب؟");
        accounts.getItems().setAll(choices);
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
        dialog.getDialogPane().setContent(new VBox(8,
                new Label("دفعات الزبون تزيد عن ديونه. يرجع له: " + DbValues.formatPrice(back) + " شيكل"),
                new HBox(16, cash, electronic), accounts));
        return dialog.showAndWait().filter(yes::equals).map(button -> new DebtService.RefundBy(
                electronic.isSelected() ? PaymentMethod.ELECTRONIC : PaymentMethod.CASH,
                accounts.getValue() == null ? null : accounts.getValue().id()));
    }

    private BigDecimal typedAmount() {
        try {
            return new BigDecimal(SalesController.normalizeDigits(amount.getText()));
        } catch (NumberFormatException e) {
            throw new BusinessException("اكتب مبلغ الدين.");
        }
    }

    private void done(String text) throws SQLException {
        clearForm();
        reload();
        message.getStyleClass().remove("error");
        message.setText(text);
    }

    private void fail(String text) {
        message.getStyleClass().remove("error");
        message.getStyleClass().add("error");
        message.setText(text);
    }

    private void clearForm() {
        editing = null;
        amount.clear();
        description.clear();
        date.setValue(LocalDate.now());
        save.setText("إضافة دين");
        formTitle.setText("دين جديد");
        cancel.setVisible(false);
    }

    private void reload() throws SQLException {
        // The filter narrows the list only; the balance above is always the full balance.
        List<Debt> debts = service.debtsOf(customer.id());
        paid = service.paidOn(customer.id());
        table.getItems().setAll(debts.stream().filter(debt -> inRange(debt, from.getValue(), to.getValue())).toList());
        table.setPlaceholder(new Label(debts.isEmpty() ? "لا توجد ديون" : "لا توجد ديون في هذا التاريخ"));
        balance.setText(customer.name() + "    الرصيد المطلوب: "
                + DbValues.formatPrice(service.balance(customer.id())) + " شيكل");
    }

    private void filter(LocalDate day) {
        from.setValue(day);
        to.setValue(day);
    }

    static boolean inRange(Debt debt, LocalDate first, LocalDate last) {
        LocalDate day = debt.dateTime().toLocalDate();
        return (first == null || !day.isBefore(first)) && (last == null || !day.isAfter(last));
    }

    static void dayPicker(DatePicker picker) {
        picker.setPrefWidth(140);
        picker.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate value) {
                return value == null ? "" : value.format(DAY);
            }

            @Override
            public LocalDate fromString(String text) {
                try {
                    return LocalDate.parse(SalesController.normalizeDigits(text), DAY);
                } catch (java.time.format.DateTimeParseException e) {
                    return null;
                }
            }
        });
    }

    private void run(Action action) {
        try {
            action.run();
        } catch (BusinessException e) {
            fail(e.getMessage());
        } catch (SQLException e) {
            e.printStackTrace();
            fail("تعذر الوصول إلى قاعدة البيانات.");
        }
    }

    private void column(String title, double width, Function<Debt, String> value) {
        TableColumn<Debt, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        table.getColumns().add(column);
    }
}
